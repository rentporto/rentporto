package pt.rentporto.booking.pricing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.pricing.domain.exception.NotInPriceListException;
import pt.rentporto.booking.pricing.domain.model.ContractExtra;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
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
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Prices calculated by hand, to the cent (RP-23, RP-24). The price list: fees of €25.00 at the airport and €50.00
 * one-way, once, and €10.00 a day for a young driver; extras GPS (€8.00/day, cap €60.00) and child seat (€6.00/day,
 * cap €60.00); coverages BASIC (free), MEDIUM (€9.00/day) and FULL (€18.00/day). The airport is OPO.
 */
class PriceCalculatorTest {

    private static final LocalDate ADULT = LocalDate.of(1990, 1, 1);

    @Test
    void addsTheRateTheCoverageTheFeesAndTheVat() {
        Price price = price(4000, List.of(), "OPO", "MAT", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"),
                ADULT, List.of(), CoverageCode.MEDIUM);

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
        Price price = price(4000, List.of(), "OPO", "OPO", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"),
                LocalDate.of(2005, 1, 1), List.of(), CoverageCode.MEDIUM);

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
        Price price = price(4000, List.of(), "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-02T10:00:00Z"),
                LocalDate.of(2002, 3, 1), List.of(), CoverageCode.BASIC);

        assertThat(price.driverAgeBand()).isEqualTo(DriverAgeBand.STANDARD);
        assertThat(price.lines()).extracting(PriceLine::type).doesNotContain(PriceLineType.YOUNG_DRIVER_FEE);
    }

    @Test
    void roundsTheVatOnceHalfUp() {
        Price price = price(3333, List.of(), "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z"),
                ADULT, List.of(), CoverageCode.BASIC);

        // 3 × 33.33 = 99.99; VAT 22.9977 → 23.00
        assertLines(price, tuple(PriceLineType.BASE_RATE, 9999L), tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(2300));
        assertThat(price.total()).isEqualTo(Money.ofCents(12299));
    }

    @Test
    void roundsEachLineOnceAndTheVatOnceHalfUp() {
        Season high = new Season("High", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 8, 31), new BigDecimal("1.15"));

        Price price = price(3333, List.of(high), "CMP", "CMP",
                period("2027-07-10T10:00:00Z", "2027-07-13T10:00:00Z"), ADULT, List.of(), CoverageCode.BASIC);

        // 3 × 33.33 × 1.15 = 114.9885 → 114.99; VAT 26.4477 → 26.45
        assertLines(price, tuple(PriceLineType.SEASON, 11499L), tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(2645));
        assertThat(price.total()).isEqualTo(Money.ofCents(14144));
    }

    @Test
    void eachDayUsesTheMultiplierOfItsSeason() {
        Season mid = new Season("Mid", LocalDate.of(2027, 6, 1), LocalDate.of(2027, 6, 30), new BigDecimal("1.2"));
        Season high = new Season("High", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 8, 31), new BigDecimal("1.5"));

        Price price = price(5000, List.of(mid, high), "CMP", "CMP",
                period("2027-06-29T09:00:00Z", "2027-07-03T09:00:00Z"), ADULT, List.of(), CoverageCode.BASIC);

        assertLines(price,
                tuple(PriceLineType.SEASON, 12000L),
                tuple(PriceLineType.SEASON, 15000L),
                tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.lines().getFirst().description()).isEqualTo("Mid season: 2 days × €50.00 × 1.2");
        assertThat(price.total()).isEqualTo(Money.ofCents(33210));
    }

    @Test
    void aRentalOf7DaysOrMoreHas10PercentOffTheRate() {
        Price price = price(4000, List.of(), "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-08T10:00:00Z"),
                ADULT, List.of(), CoverageCode.BASIC);

        assertLines(price,
                tuple(PriceLineType.BASE_RATE, 28000L),
                tuple(PriceLineType.DURATION_DISCOUNT, 2800L),
                tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.vat()).isEqualTo(Money.ofCents(5796));
        assertThat(price.total()).isEqualTo(Money.ofCents(30996));
    }

    @Test
    void aDayIs24HoursWith59MinutesOfTolerance() {
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-01T10:30:00Z").days()).isEqualTo(1);
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-07T10:59:00Z").days()).isEqualTo(6);
        assertThat(period("2027-03-01T10:00:00Z", "2027-03-07T11:00:00Z").days()).isEqualTo(7);
    }

    @Test
    void anExtraNeverCostsMoreThanItsCapForEachUnit() {
        Price price = price(4000, List.of(), "CMP", "CMP", period("2027-03-01T10:00:00Z", "2027-03-11T10:00:00Z"),
                ADULT, List.of(new ExtraChoice("GPS", 1), new ExtraChoice("CHILD_SEAT", 2)), CoverageCode.BASIC);

        assertLines(price,
                tuple(PriceLineType.BASE_RATE, 40000L),
                tuple(PriceLineType.DURATION_DISCOUNT, 4000L),
                tuple(PriceLineType.EXTRA, 6000L),
                tuple(PriceLineType.EXTRA, 12000L),
                tuple(PriceLineType.COVERAGE, 0L));
        assertThat(price.total()).isEqualTo(Money.ofCents(66420));
        assertThat(price.terms().extras()).containsExactly(
                new ContractExtra("GPS", Money.ofCents(800), Money.ofCents(6000)),
                new ContractExtra("CHILD_SEAT", Money.ofCents(1200), Money.ofCents(12000)));
    }

    @Test
    void theExcessAndTheDepositAreThoseOfTheCoverageChosen() {
        RentalPeriod threeDays = period("2027-03-01T10:00:00Z", "2027-03-04T10:00:00Z");

        Price full = price(4000, List.of(), "CMP", "CMP", threeDays, ADULT, List.of(), CoverageCode.FULL);
        Price medium = price(4000, List.of(), "CMP", "CMP", threeDays, ADULT, List.of(), CoverageCode.MEDIUM);

        assertThat(full.terms().excess()).isEqualTo(Money.ZERO);
        assertThat(full.terms().deposit()).isEqualTo(Money.ofCents(30000));
        assertThat(medium.terms().excess()).isEqualTo(Money.ofCents(75000));
        assertThat(medium.terms().deposit()).isEqualTo(Money.ofCents(50000));
        assertThat(full.terms().fuelPricePerLitre()).isEqualTo(Money.ofCents(200));
        assertThat(full.terms().refuellingFee()).isEqualTo(Money.ofCents(1500));
        assertThat(full.terms().dailyRate()).isEqualTo(Money.ofCents(4000));
    }

    @Test
    void anExtraOutsideThePriceListCannotBeQuoted() {
        assertThatThrownBy(() -> price(4000, List.of(), "CMP", "CMP",
                period("2027-03-01T10:00:00Z", "2027-03-02T10:00:00Z"), ADULT,
                List.of(new ExtraChoice("ROOF_BOX", 1)), CoverageCode.BASIC))
                .isInstanceOf(NotInPriceListException.class)
                .hasMessageContaining("ROOF_BOX");
    }

    private static void assertLines(Price price, org.assertj.core.groups.Tuple... lines) {
        assertThat(price.lines())
                .extracting(PriceLine::type, line -> line.amount().cents())
                .containsExactly(lines);
    }

    private static Price price(long dailyRateCents, List<Season> seasons, String pickupStation, String returnStation,
            RentalPeriod period, LocalDate birthDate, List<ExtraChoice> extras, CoverageCode coverage) {
        PriceList priceList = new PriceList(
                new RateCard("ECMR", Money.ofCents(dailyRateCents)),
                seasons,
                List.of(new Fee(FeeCode.AIRPORT, Money.ofCents(2500), FeeBasis.RENTAL),
                        new Fee(FeeCode.ONE_WAY, Money.ofCents(5000), FeeBasis.RENTAL),
                        new Fee(FeeCode.YOUNG_DRIVER, Money.ofCents(1000), FeeBasis.DAY)),
                List.of(new Extra("GPS", "GPS", Money.ofCents(800), Money.ofCents(6000)),
                        new Extra("CHILD_SEAT", "Child seat", Money.ofCents(600), Money.ofCents(6000))),
                List.of(new Coverage(CoverageCode.BASIC, Money.ZERO, Money.ofCents(150000), Money.ofCents(100000)),
                        new Coverage(CoverageCode.MEDIUM, Money.ofCents(900), Money.ofCents(75000),
                                Money.ofCents(50000)),
                        new Coverage(CoverageCode.FULL, Money.ofCents(1800), Money.ZERO, Money.ofCents(30000))),
                new PricingSettings(Set.of("OPO"), Money.ofCents(200), Money.ofCents(1500)));
        return PriceCalculator.price(
                new RentalRequest("ECMR", pickupStation, returnStation, period, birthDate, extras, coverage),
                priceList);
    }

    private static RentalPeriod period(String pickupAt, String returnAt) {
        return new RentalPeriod(Instant.parse(pickupAt), Instant.parse(returnAt));
    }
}
