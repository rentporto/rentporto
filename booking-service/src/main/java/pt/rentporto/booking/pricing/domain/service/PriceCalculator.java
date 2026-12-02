package pt.rentporto.booking.pricing.domain.service;

import java.math.BigDecimal;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Price;
import pt.rentporto.booking.pricing.domain.model.PriceLine;
import pt.rentporto.booking.pricing.domain.model.PriceLineType;
import pt.rentporto.booking.pricing.domain.model.PriceList;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;

/**
 * Prices a rental, with the same rules at every station:
 * <ol>
 *   <li><b>Rate:</b> the daily rate of the category for each day.</li>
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

    /** Age from which a driver pays no young driver fee. */
    public static final int YOUNG_DRIVER_AGE = 25;

    private PriceCalculator() {
    }

    /**
     * Prices a rental.
     *
     * @param request   what the customer asks
     * @param priceList price list of the category
     * @return the lines, the VAT and the total
     * @throws pt.rentporto.booking.pricing.domain.exception.NotInPriceListException if the coverage is not in the
     *                                                                               price list
     */
    public static Price price(RentalRequest request, PriceList priceList) {
        int days = request.period().days();
        DriverAgeBand ageBand = ageBand(request);
        Money dailyRate = priceList.rateCard().dailyRate();
        List<PriceLine> lines = new ArrayList<>();
        lines.add(new PriceLine(PriceLineType.BASE_RATE, days + " days × " + dailyRate, dailyRate.times(days)));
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
        return new Price(days, ageBand, lines, vat, net.plus(vat));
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
        Money sum = Money.ZERO;
        for (PriceLine line : lines) {
            sum = sum.plus(line.amount());
        }
        return sum;
    }
}
