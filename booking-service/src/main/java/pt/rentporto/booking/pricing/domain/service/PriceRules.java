package pt.rentporto.booking.pricing.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.exception.UnknownExtraException;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeBasis;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Prices;
import pt.rentporto.booking.pricing.domain.model.QuoteLine;
import pt.rentporto.booking.pricing.domain.model.QuoteLineType;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Rules of the price of a rental, the same at every station:
 * <ul>
 *   <li>the rate component: each day of the rental at the daily rate of the category, times the multiplier of the
 *       season the day falls in; the days outside any season are one {@code BASE_RATE} line, the days of each
 *       season one {@code SEASON} line;</li>
 *   <li>a duration discount of 10% of the rate component, for a rental of 7 days or more; it is the only line that
 *       is subtracted;</li>
 *   <li>each extra chosen: its price per day times the days, up to its cap, times the units;</li>
 *   <li>the price per day of the coverage times the days;</li>
 *   <li>the airport fee, when the pick-up or the return is at an airport station;</li>
 *   <li>the one-way fee, when the return station differs from the pick-up station;</li>
 *   <li>the young driver fee, when the driver is under 25 on the day of the pick-up.</li>
 * </ul>
 * A fee is charged per day or once per rental, as the price list says, and is not charged if it is not in the price
 * list. Each line is rounded once, to the cent (ADR-14); the VAT is added on their total by the quote.
 */
public final class PriceRules {

    /** Days from which the duration discount applies. */
    public static final int DISCOUNT_FROM_DAYS = 7;

    /** Share of the rate component taken off by the duration discount. */
    static final BigDecimal DISCOUNT_RATE = new BigDecimal("0.10");

    private PriceRules() {
    }

    /**
     * Price lines of a rental, in the order they are shown.
     *
     * @param rental     what the customer wants to rent
     * @param rentalDays days charged
     * @param prices     the price list as it is now
     * @param airport    whether the pick-up or the return is at an airport station
     * @return the lines
     * @throws UnknownExtraException if an extra chosen is not in the price list
     */
    public static List<QuoteLine> lines(RentalRequest rental, int rentalDays, Prices prices, boolean airport) {
        List<QuoteLine> lines = new ArrayList<>(rateComponent(rental, rentalDays, prices));
        if (rentalDays >= DISCOUNT_FROM_DAYS) {
            lines.add(durationDiscount(sum(lines)));
        }
        for (ExtraChoice choice : rental.extras()) {
            lines.add(extra(choice, rentalDays, prices.extras()));
        }
        Coverage coverage = prices.coverage();
        lines.add(perDay(QuoteLineType.COVERAGE, coverage.code() + " coverage", coverage.pricePerDay(), rentalDays));
        if (airport) {
            fee(prices.fees(), FeeCode.AIRPORT, QuoteLineType.AIRPORT_FEE, "Airport fee", rentalDays)
                    .ifPresent(lines::add);
        }
        if (!rental.pickupStation().equals(rental.returnStation())) {
            fee(prices.fees(), FeeCode.ONE_WAY, QuoteLineType.ONE_WAY_FEE,
                    "One-way fee, " + rental.pickupStation() + " to " + rental.returnStation(), rentalDays)
                    .ifPresent(lines::add);
        }
        if (rental.driverAgeBand() == DriverAgeBand.UNDER_25) {
            fee(prices.fees(), FeeCode.YOUNG_DRIVER, QuoteLineType.YOUNG_DRIVER_FEE, "Young driver fee", rentalDays)
                    .ifPresent(lines::add);
        }
        return List.copyOf(lines);
    }

    /**
     * Total of a list of lines: the sum of the lines, less the discounts.
     *
     * @param lines the lines
     * @return the total, never negative
     */
    public static Money total(List<QuoteLine> lines) {
        long cents = lines.stream()
                .mapToLong(line -> line.type() == QuoteLineType.DURATION_DISCOUNT
                        ? -line.amountCents()
                        : line.amountCents())
                .sum();
        return Money.ofCents(cents);
    }

    private static List<QuoteLine> rateComponent(RentalRequest rental, int rentalDays, Prices prices) {
        Money dailyRate = prices.rateCard().dailyRate();
        int daysOutside = 0;
        Map<Season, Integer> daysBySeason = new LinkedHashMap<>();
        for (int day = 0; day < rentalDays; day++) {
            Optional<Season> season = seasonOf(rental.pickupDay().plusDays(day), prices.seasons());
            if (season.isPresent()) {
                daysBySeason.merge(season.get(), 1, Integer::sum);
            } else {
                daysOutside++;
            }
        }
        List<QuoteLine> lines = new ArrayList<>();
        if (daysOutside > 0) {
            lines.add(perDay(QuoteLineType.BASE_RATE, "Daily rate", dailyRate, daysOutside));
        }
        daysBySeason.forEach((season, days) -> {
            BigDecimal factor = season.multiplier().multiply(BigDecimal.valueOf(days));
            String description = String.format(Locale.ROOT, "%s season, %d %s at %s EUR per day × %s",
                    season.name(), days, days == 1 ? "day" : "days", euros(dailyRate),
                    season.multiplier().stripTrailingZeros().toPlainString());
            lines.add(QuoteLine.of(QuoteLineType.SEASON, description, dailyRate.times(factor)));
        });
        return lines;
    }

    private static Optional<Season> seasonOf(LocalDate day, List<Season> seasons) {
        return seasons.stream()
                .filter(season -> !day.isBefore(season.firstDay()) && !day.isAfter(season.lastDay()))
                .findFirst();
    }

    private static Money sum(List<QuoteLine> lines) {
        return lines.stream().map(QuoteLine::amount).reduce(Money.ZERO, Money::plus);
    }

    private static QuoteLine durationDiscount(Money rateComponent) {
        String description = String.format(Locale.ROOT, "Duration discount, 10%% of %s EUR", euros(rateComponent));
        return QuoteLine.of(QuoteLineType.DURATION_DISCOUNT, description, rateComponent.times(DISCOUNT_RATE));
    }

    private static QuoteLine extra(ExtraChoice choice, int rentalDays, List<Extra> extras) {
        Extra extra = extras.stream()
                .filter(candidate -> candidate.code().equals(choice.code()))
                .findFirst()
                .orElseThrow(() -> new UnknownExtraException(choice.code()));
        Money perUnit = extra.pricePerDay().times(BigDecimal.valueOf(rentalDays));
        boolean capped = perUnit.cents() > extra.cap().cents();
        if (capped) {
            perUnit = extra.cap();
        }
        String description = String.format(Locale.ROOT, "%s × %d, %d %s at %s EUR per day%s",
                extra.name(), choice.quantity(), rentalDays, rentalDays == 1 ? "day" : "days",
                euros(extra.pricePerDay()), capped ? ", capped at " + euros(extra.cap()) + " EUR" : "");
        return QuoteLine.of(QuoteLineType.EXTRA, description, perUnit.times(BigDecimal.valueOf(choice.quantity())));
    }

    private static Optional<QuoteLine> fee(
            List<Fee> fees, FeeCode code, QuoteLineType type, String name, int rentalDays) {
        return fees.stream()
                .filter(fee -> fee.code() == code)
                .findFirst()
                .map(fee -> fee.basis() == FeeBasis.DAY
                        ? perDay(type, name, fee.amount(), rentalDays)
                        : QuoteLine.of(type, name, fee.amount()));
    }

    private static QuoteLine perDay(QuoteLineType type, String name, Money pricePerDay, int days) {
        String description = String.format(Locale.ROOT, "%s, %d %s at %s EUR per day",
                name, days, days == 1 ? "day" : "days", euros(pricePerDay));
        return QuoteLine.of(type, description, pricePerDay.times(BigDecimal.valueOf(days)));
    }

    private static String euros(Money money) {
        return String.format(Locale.ROOT, "%d.%02d", money.cents() / 100, money.cents() % 100);
    }
}
