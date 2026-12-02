package pt.rentporto.booking.pricing.domain.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeBasis;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.QuoteLine;
import pt.rentporto.booking.pricing.domain.model.QuoteLineType;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;

/**
 * Mandatory rules of the price of a rental, the same at every station:
 * <ul>
 *   <li>the daily rate of the category times the days;</li>
 *   <li>the price per day of the coverage times the days;</li>
 *   <li>the airport fee, when the pick-up or the return is at an airport station;</li>
 *   <li>the one-way fee, when the return station differs from the pick-up station;</li>
 *   <li>the young driver fee, when the driver is under 25 on the day of the pick-up.</li>
 * </ul>
 * A fee is charged per day or once per rental, as the price list says, and is not charged if it is not in the price
 * list. Each line is rounded once, to the cent (ADR-14); the VAT is added on their sum by the quote.
 */
public final class PriceRules {

    private PriceRules() {
    }

    /**
     * Price lines of a rental, in the order they are shown.
     *
     * @param rental     what the customer wants to rent
     * @param rentalDays days charged
     * @param rateCard   rate card of the category
     * @param coverage   coverage chosen
     * @param fees       fees of the price list
     * @param airport    whether the pick-up or the return is at an airport station
     * @return the lines
     */
    public static List<QuoteLine> lines(
            RentalRequest rental, int rentalDays, RateCard rateCard, Coverage coverage, List<Fee> fees,
            boolean airport) {
        List<QuoteLine> lines = new ArrayList<>();
        lines.add(perDay(QuoteLineType.BASE_RATE, "Daily rate", rateCard.dailyRate(), rentalDays));
        lines.add(perDay(QuoteLineType.COVERAGE, coverage.code() + " coverage", coverage.pricePerDay(), rentalDays));
        if (airport) {
            fee(fees, FeeCode.AIRPORT, QuoteLineType.AIRPORT_FEE, "Airport fee", rentalDays).ifPresent(lines::add);
        }
        if (!rental.pickupStation().equals(rental.returnStation())) {
            fee(fees, FeeCode.ONE_WAY, QuoteLineType.ONE_WAY_FEE,
                    "One-way fee, " + rental.pickupStation() + " to " + rental.returnStation(), rentalDays)
                    .ifPresent(lines::add);
        }
        if (rental.driverAgeBand() == DriverAgeBand.UNDER_25) {
            fee(fees, FeeCode.YOUNG_DRIVER, QuoteLineType.YOUNG_DRIVER_FEE, "Young driver fee", rentalDays)
                    .ifPresent(lines::add);
        }
        return List.copyOf(lines);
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
