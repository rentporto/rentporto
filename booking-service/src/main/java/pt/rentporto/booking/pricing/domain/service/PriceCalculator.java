package pt.rentporto.booking.pricing.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.ContractExtra;
import pt.rentporto.booking.pricing.domain.model.ContractTerms;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Price;
import pt.rentporto.booking.pricing.domain.model.PriceLine;
import pt.rentporto.booking.pricing.domain.model.PriceLineType;
import pt.rentporto.booking.pricing.domain.model.PriceList;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Prices a rental, with the same rules at every station:
 * <ol>
 *   <li><b>Rate:</b> the daily rate of the category for each day, times the multiplier of the season of that day.
 *       Days outside any season make a {@code BASE_RATE} line; each season makes a {@code SEASON} line.</li>
 *   <li><b>Duration discount:</b> 10% of the rate lines for a rental of 7 or more days.</li>
 *   <li><b>Extras:</b> the price per day of each unit, up to its cap for the whole rental.</li>
 *   <li><b>Coverage:</b> its price per day.</li>
 *   <li><b>Fees:</b> airport (pick-up or return at an airport station), one-way (another return station) and young
 *       driver (under 25 on the pick-up date), per day or once.</li>
 *   <li><b>VAT:</b> 23% of the sum of the lines.</li>
 * </ol>
 * Each line is rounded once, half up, and the VAT is rounded once on the sum of the rounded lines (ADR-14).
 */
public final class PriceCalculator {

    /** VAT rate in Portugal. */
    public static final BigDecimal VAT_RATE = new BigDecimal("0.23");

    /** Discount on the rate for a long rental. */
    public static final BigDecimal DURATION_DISCOUNT = new BigDecimal("0.10");

    /** Days from which the duration discount applies. */
    public static final int DURATION_DISCOUNT_DAYS = 7;

    /** Age from which a driver pays no young driver fee. */
    public static final int YOUNG_DRIVER_AGE = 25;

    private PriceCalculator() {
    }

    /**
     * Prices a rental.
     *
     * @param request   what the customer asks
     * @param priceList price list of the category
     * @return the lines, the VAT, the total and the terms
     * @throws pt.rentporto.booking.pricing.domain.exception.NotInPriceListException if an extra or the coverage
     *                                                                               is not in the price list
     */
    public static Price price(RentalRequest request, PriceList priceList) {
        int days = request.period().days();
        DriverAgeBand ageBand = ageBand(request);
        List<PriceLine> lines = new ArrayList<>(rateLines(request, priceList, days));
        Money rate = sum(lines);
        if (days >= DURATION_DISCOUNT_DAYS) {
            lines.add(new PriceLine(PriceLineType.DURATION_DISCOUNT,
                    "10% off the rate for " + DURATION_DISCOUNT_DAYS + " or more days", rate.times(DURATION_DISCOUNT)));
        }
        List<ContractExtra> extras = new ArrayList<>();
        for (ExtraChoice choice : request.extras()) {
            Extra extra = priceList.extra(choice.code());
            lines.add(new PriceLine(PriceLineType.EXTRA,
                    extra.name() + " × " + choice.quantity() + ": " + days + " days × " + extra.pricePerDay()
                            + ", up to " + extra.cap() + " each",
                    extra.charge(days).times(choice.quantity())));
            extras.add(new ContractExtra(
                    extra.code(), extra.pricePerDay().times(choice.quantity()), extra.cap().times(choice.quantity())));
        }
        Coverage coverage = priceList.coverage(request.coverage());
        lines.add(new PriceLine(PriceLineType.COVERAGE,
                coverage.code() + " coverage: " + days + " days × " + coverage.pricePerDay(),
                coverage.pricePerDay().times(days)));
        if (priceList.settings().airportStations().contains(request.pickupStation())
                || priceList.settings().airportStations().contains(request.returnStation())) {
            fee(priceList, FeeCode.AIRPORT, days, "Airport fee")
                    .ifPresent(lines::add);
        }
        if (request.oneWay()) {
            fee(priceList, FeeCode.ONE_WAY, days,
                    "One-way fee: " + request.pickupStation() + " → " + request.returnStation())
                    .ifPresent(lines::add);
        }
        if (ageBand == DriverAgeBand.UNDER_25) {
            fee(priceList, FeeCode.YOUNG_DRIVER, days, "Young driver fee")
                    .ifPresent(lines::add);
        }
        Money net = sum(lines);
        Money vat = net.times(VAT_RATE);
        ContractTerms terms = new ContractTerms(priceList.rateCard().dailyRate(), extras, coverage.code(),
                coverage.excess(), coverage.deposit(), priceList.settings().fuelPricePerLitre(),
                priceList.settings().refuellingFee());
        return new Price(days, ageBand, lines, vat, net.plus(vat), terms);
    }

    private static List<PriceLine> rateLines(RentalRequest request, PriceList priceList, int days) {
        Money dailyRate = priceList.rateCard().dailyRate();
        Map<Optional<Season>, Integer> daysBySeason = new LinkedHashMap<>();
        for (LocalDate date : request.period().chargedDates()) {
            daysBySeason.merge(priceList.seasonOf(date), 1, Integer::sum);
        }
        List<PriceLine> lines = new ArrayList<>();
        daysBySeason.forEach((season, count) -> lines.add(season
                .map(s -> new PriceLine(PriceLineType.SEASON,
                        s.name() + " season: " + count + " days × " + dailyRate + " × " + s.multiplier()
                                .stripTrailingZeros().toPlainString(),
                        dailyRate.times(count).times(s.multiplier())))
                .orElseGet(() -> new PriceLine(PriceLineType.BASE_RATE,
                        count + " days × " + dailyRate, dailyRate.times(count)))));
        return lines;
    }

    private static Optional<PriceLine> fee(PriceList priceList, FeeCode code, int days, String description) {
        return priceList.fee(code).map(fee -> new PriceLine(type(code), describe(fee, days, description),
                fee.charge(days)));
    }

    private static String describe(Fee fee, int days, String description) {
        return switch (fee.per()) {
            case DAY -> description + ": " + days + " days × " + fee.amount();
            case RENTAL -> description;
        };
    }

    private static PriceLineType type(FeeCode code) {
        return switch (code) {
            case AIRPORT -> PriceLineType.AIRPORT_FEE;
            case ONE_WAY -> PriceLineType.ONE_WAY_FEE;
            case YOUNG_DRIVER -> PriceLineType.YOUNG_DRIVER_FEE;
        };
    }

    private static DriverAgeBand ageBand(RentalRequest request) {
        int age = Period.between(request.driverBirthDate(), request.period().pickupDate()).getYears();
        return age < YOUNG_DRIVER_AGE ? DriverAgeBand.UNDER_25 : DriverAgeBand.STANDARD;
    }

    private static Money sum(List<PriceLine> lines) {
        Money charges = Money.ZERO;
        Money discounts = Money.ZERO;
        for (PriceLine line : lines) {
            if (line.discount()) {
                discounts = discounts.plus(line.amount());
            } else {
                charges = charges.plus(line.amount());
            }
        }
        return charges.minus(discounts);
    }
}
