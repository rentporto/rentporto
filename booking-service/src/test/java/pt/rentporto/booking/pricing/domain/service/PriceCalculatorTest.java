package pt.rentporto.booking.pricing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeBasis;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Price;
import pt.rentporto.booking.pricing.domain.model.PriceLine;
import pt.rentporto.booking.pricing.domain.model.PriceLineType;
import pt.rentporto.booking.pricing.domain.model.PriceList;
import pt.rentporto.booking.pricing.domain.model.PricingSettings;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalPeriod;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;

/**
 * Prices calculated by hand, to the cent (RP-23). The price list: fees of €25.00 at the airport and €50.00 one-way,
 * once, and €10.00 a day for a young driver; coverages BASIC (free), MEDIUM (€9.00/day) and FULL (€18.00/day). The
 * airport is OPO.
 */
class PriceCalculatorTest {

    private static final LocalDate ADULT = LocalDate.of(1990, 1, 1);

    @Test
    void addsTheRateTheCoverageTheFeesAndTheVat() {
        Price price = price(4000, "OPO", "MAT", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"),
                ADULT, CoverageCode.MEDIUM);

        assertThat(price.rentalDays()).isEqualTo(3);
        assertLines(price,
                tuple(PriceLineType.BASE_RATE, 12000L),
                tuple(PriceLineType.COVERAGE, 2700L),
                tuple(PriceLineType.AIRPORT_FEE, 2500L),
                tuple(PriceLineType.ONE_WAY_FEE, 5000L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(5106));
        assertThat(price.total()).isEqualTo(Money.ofCents(27306));
    }

    @Test
    void aDriverUnder25PaysTheYoungDriverFeeForEachDay() {
        Price price = price(4000, "OPO", "OPO", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"),
                LocalDate.of(2005, 1, 1), CoverageCode.MEDIUM);

        assertThat(price.driverAgeBand()).isEqualTo(DriverAgeBand.UNDER_25);
        assertLines(price,
                tuple(PriceLineType.BASE_RATE, 12000L),
                tuple(PriceLineType.COVERAGE, 2700L),
                tuple(PriceLineType.AIRPORT_FEE, 2500L),
                tuple(PriceLineType.YOUNG_DRIVER_FEE, 3000L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(4646));
        assertThat(price.total()).isEqualTo(Money.ofCents(24846));
    }

    @Test
    void aDriverWhoTurns25OnThePickUpDayPaysNoYoungDriverFee() {
        Price price = price(4000, "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-02T10:00:00Z"),
                LocalDate.of(2002, 3, 1), CoverageCode.BASIC);

        assertThat(price.driverAgeBand()).isEqualTo(DriverAgeBand.STANDARD);
        assertThat(price.lines()).extracting(PriceLine::type).doesNotContain(PriceLineType.YOUNG_DRIVER_FEE);
    }

    @Test
    void roundsTheVatOnceHalfUp() {
        Price price = price(3333, "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"), ADULT,
                CoverageCode.BASIC);

        // 3 × 33.33 = 99.99; VAT 22.9977 → 23.00
        assertLines(price, tuple(PriceLineType.BASE_RATE, 9999L), tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(2300));
        assertThat(price.total()).isEqualTo(Money.ofCents(12299));
    }

    @Test
    void aDayIs24HoursWith59MinutesOfTolerance() {
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-01T10:30:00Z").days()).isEqualTo(1);
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-07T10:59:00Z").days()).isEqualTo(6);
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-07T11:00:00Z").days()).isEqualTo(7);
    }

    private static void assertLines(Price price, org.assertj.core.groups.Tuple... lines) {
        assertThat(price.lines())
                .extracting(PriceLine::type, line -> line.amount().cents())
                .containsExactly(lines);
    }

    private static Price price(long dailyRateCents, String pickupStation, String returnStation, RentalPeriod period,
            LocalDate birthDate, CoverageCode coverage) {
        PriceList priceList = new PriceList(
                new RateCard("ECMR", Money.ofCents(dailyRateCents)),
                List.of(new Fee(FeeCode.AIRPORT, Money.ofCents(2500), FeeBasis.RENTAL),
                        new Fee(FeeCode.ONE_WAY, Money.ofCents(5000), FeeBasis.RENTAL),
                        new Fee(FeeCode.YOUNG_DRIVER, Money.ofCents(1000), FeeBasis.DAY)),
                List.of(new Coverage(CoverageCode.BASIC, Money.ZERO, Money.ofCents(150000), Money.ofCents(100000)),
                        new Coverage(CoverageCode.MEDIUM, Money.ofCents(900), Money.ofCents(75000),
                                Money.ofCents(50000)),
                        new Coverage(CoverageCode.FULL, Money.ofCents(1800), Money.ZERO, Money.ofCents(30000))),
                new PricingSettings(Set.of("OPO")));
        return PriceCalculator.price(
                new RentalRequest("ECMR", pickupStation, returnStation, period, birthDate, coverage),
                priceList);
    }

    private static RentalPeriod period(String pickupAt, String returnAt) {
        return new RentalPeriod(Instant.parse(pickupAt), Instant.parse(returnAt));
    }
}
