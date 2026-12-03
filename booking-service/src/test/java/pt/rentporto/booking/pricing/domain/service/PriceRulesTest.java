package pt.rentporto.booking.pricing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.pricing.domain.exception.DuplicateCodeException;
import pt.rentporto.booking.pricing.domain.exception.UnknownExtraException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeBasis;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.FuelCharges;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Prices;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.QuoteLine;
import pt.rentporto.booking.pricing.domain.model.QuoteLineType;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * The rules of the price, checked against totals calculated by hand, with the starting price list: airport fee €25.00
 * per rental, one-way fee €40.00 per rental, young driver fee €10.00 per day, coverages BASIC €0.00, MEDIUM €12.00 and
 * FULL €25.00 per day, extras child seat €5.00 per day up to €25.00 and GPS €7.00 per day up to €35.00. OPO is the only
 * airport station. The seasons are Mid (15 to 30 June, × 1.2) and High (July and August, × 1.4).
 */
class PriceRulesTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2026-07-01T09:00:00Z");

    private static final List<Fee> FEES = List.of(
            Fee.of(FeeCode.AIRPORT, Money.ofCents(2500), FeeBasis.RENTAL),
            Fee.of(FeeCode.ONE_WAY, Money.ofCents(4000), FeeBasis.RENTAL),
            Fee.of(FeeCode.YOUNG_DRIVER, Money.ofCents(1000), FeeBasis.DAY));

    private static final List<Extra> EXTRAS = List.of(
            Extra.of("CHILD_SEAT", "Child seat", Money.ofCents(500), Money.ofCents(2500)),
            Extra.of("GPS", "GPS navigator", Money.ofCents(700), Money.ofCents(3500)));

    private static final FuelCharges FUEL = new FuelCharges(Money.ofCents(215), Money.ofCents(2500));

    private static final List<Season> SEASONS = List.of(
            Season.of("Mid", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 30), new BigDecimal("1.2")),
            Season.of("High", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 8, 31), new BigDecimal("1.4")));

    /**
     * Each row: rate, days, coverage, stations, age band, then the sum of the lines, the VAT (23% of the sum, rounded
     * half up) and the total, calculated by hand.
     */
    @ParameterizedTest(name = "{0} cents × {1} days, {2}, {3}→{4}, {5}: total {8}")
    @CsvSource({
            // 4500×3 + 1200×3 = 13500 + 3600 = 17100; VAT 3933; total 21033
            "4500, 3, MEDIUM, CMP, CMP, STANDARD, 17100, 3933, 21033",
            // 17100 + airport 2500 = 19600; VAT 4508; total 24108
            "4500, 3, MEDIUM, OPO, OPO, STANDARD, 19600, 4508, 24108",
            // 13500 + 2500×3 + one-way 4000 = 25000; VAT 5750; total 30750
            "4500, 3, FULL, CMP, MAT, STANDARD, 25000, 5750, 30750",
            // 13500 + 0 + young driver 1000×3 = 16500; VAT 3795; total 20295
            "4500, 3, BASIC, CMP, CMP, UNDER_25, 16500, 3795, 20295",
            // 3999×5 + 1200×5 + 2500 + 4000 + 1000×5 = 19995 + 6000 + 2500 + 4000 + 5000 = 37495;
            // VAT 8623.85 → 8624; total 46119
            "3999, 5, MEDIUM, TRD, OPO, UNDER_25, 37495, 8624, 46119",
            // 4550 + 1200 = 5750; VAT 1322.50 → 1323 (half up); total 7073
            "4550, 1, MEDIUM, MAT, MAT, STANDARD, 5750, 1323, 7073"
    })
    void theTotalsMatchTheCasesCalculatedByHandToTheCent(
            long rate, int days, CoverageCode coverage, String pickup, String dropOff, DriverAgeBand band,
            long sum, long vat, long total) {
        Quote quote = quote(rate, days, coverage, pickup, dropOff, band, FEES);

        assertThat(quote.rentalDays()).isEqualTo(days);
        assertThat(quote.lines().stream().mapToLong(QuoteLine::amountCents).sum()).isEqualTo(sum);
        assertThat(quote.vat()).isEqualTo(Money.ofCents(vat));
        assertThat(quote.total()).isEqualTo(Money.ofCents(total));
    }

    @Test
    void theLinesShowTheRateTheCoverageAndEachFeeThatApplies() {
        Quote quote = quote(4500, 3, CoverageCode.MEDIUM, "OPO", "MAT", DriverAgeBand.UNDER_25, FEES);

        assertThat(quote.lines()).extracting(QuoteLine::type, QuoteLine::description, QuoteLine::amountCents)
                .containsExactly(
                        tuple(QuoteLineType.BASE_RATE,
                                "Daily rate, 3 days at 45.00 EUR per day", 13500L),
                        tuple(QuoteLineType.COVERAGE,
                                "MEDIUM coverage, 3 days at 12.00 EUR per day", 3600L),
                        tuple(QuoteLineType.AIRPORT_FEE, "Airport fee", 2500L),
                        tuple(QuoteLineType.ONE_WAY_FEE,
                                "One-way fee, OPO to MAT", 4000L),
                        tuple(QuoteLineType.YOUNG_DRIVER_FEE,
                                "Young driver fee, 3 days at 10.00 EUR per day", 3000L));
    }

    @Test
    void aFeeIsChargedOnTheBasisOfThePriceListAndNotAtAllWhenItIsNotInIt() {
        List<Fee> fees = List.of(Fee.of(FeeCode.AIRPORT, Money.ofCents(500), FeeBasis.DAY));

        Quote quote = quote(4500, 2, CoverageCode.BASIC, "OPO", "CMP", DriverAgeBand.UNDER_25, fees);

        assertThat(quote.lines()).extracting(QuoteLine::type)
                .containsExactly(QuoteLineType.BASE_RATE, QuoteLineType.COVERAGE, QuoteLineType.AIRPORT_FEE);
        assertThat(quote.lines().get(2).amount()).isEqualTo(Money.ofCents(1000));
    }

    @Test
    void eachDayOfAPeriodThatSpansTwoSeasonsUsesTheMultiplierOfItsSeason() {
        // 29 and 30 June in Mid, 1 and 2 July in High:
        // 4500×1.2×2 + 4500×1.4×2 + 1200×4 = 10800 + 12600 + 4800 = 28200; VAT 6486; total 34686
        Quote quote = quote(4500, Instant.parse("2026-06-29T09:00:00Z"), 4, List.of());

        assertThat(quote.lines()).extracting(QuoteLine::type, QuoteLine::description, QuoteLine::amountCents)
                .containsExactly(
                        tuple(QuoteLineType.SEASON, "Mid season, 2 days at 45.00 EUR per day × 1.2", 10800L),
                        tuple(QuoteLineType.SEASON, "High season, 2 days at 45.00 EUR per day × 1.4", 12600L),
                        tuple(QuoteLineType.COVERAGE, "MEDIUM coverage, 4 days at 12.00 EUR per day", 4800L));
        assertThat(quote.vat()).isEqualTo(Money.ofCents(6486));
        assertThat(quote.total()).isEqualTo(Money.ofCents(34686));
    }

    @Test
    void theDaysOutsideAnySeasonKeepTheDailyRate() {
        // 13 and 14 June outside, 15 June in Mid: 4500×2 + 4500×1.2×1 + 1200×3 = 9000 + 5400 + 3600 = 18000
        Quote quote = quote(4500, Instant.parse("2026-06-13T09:00:00Z"), 3, List.of());

        assertThat(quote.lines()).extracting(QuoteLine::type, QuoteLine::amountCents).containsExactly(
                tuple(QuoteLineType.BASE_RATE, 9000L),
                tuple(QuoteLineType.SEASON, 5400L),
                tuple(QuoteLineType.COVERAGE, 3600L));
        assertThat(quote.total()).isEqualTo(Money.ofCents(22140));
    }

    @Test
    void aSeasonLineIsRoundedOnceToTheCent() {
        Season peak = Season.of("Peak", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), new BigDecimal("1.15"));

        // 4555×1.15×3 = 15714.75 → 15715
        Quote quote = quote(4555, PICKUP, 3, CoverageCode.BASIC, "CMP", "CMP", DriverAgeBand.STANDARD, FEES,
                List.of(peak), List.of());

        assertThat(quote.lines().getFirst().amount()).isEqualTo(Money.ofCents(15715));
    }

    /**
     * Each row: rate, pick-up, days, then the rate component, the discount, the total of the lines, the VAT and the
     * total, calculated by hand, with the MEDIUM coverage at a city station.
     */
    @ParameterizedTest(name = "{0} cents × {2} days from {1}: discount {4}, total {7}")
    @CsvSource({
            // 6 days, no discount: 4500×6 = 27000; + 1200×6 = 34200; VAT 7866; total 42066
            "4500, 2026-05-01T09:00:00Z, 6, 27000, 0, 34200, 7866, 42066",
            // 7 days: 4500×7 = 31500; discount 3150; 31500 − 3150 + 8400 = 36750; VAT 8452.50 → 8453; total 45203
            "4500, 2026-05-01T09:00:00Z, 7, 31500, 3150, 36750, 8453, 45203",
            // 7 days in High: 4500×1.4×7 = 44100; discount 4410; 44100 − 4410 + 8400 = 48090; VAT 11060.70 → 11061
            "4500, 2026-07-01T09:00:00Z, 7, 44100, 4410, 48090, 11061, 59151",
            // 7 days: 4555×7 = 31885; discount 3188.50 → 3189; 31885 − 3189 + 8400 = 37096; VAT 8532.08 → 8532
            "4555, 2026-05-01T09:00:00Z, 7, 31885, 3189, 37096, 8532, 45628"
    })
    void aRentalOf7DaysOrMoreTakes10PercentOffTheRateComponent(
            long rate, Instant pickupAt, int days, long rateComponent, long discount, long lines, long vat,
            long total) {
        Quote quote = quote(rate, pickupAt, days, List.of());

        assertThat(quote.lines().stream()
                .filter(line -> line.type() == QuoteLineType.BASE_RATE || line.type() == QuoteLineType.SEASON)
                .mapToLong(QuoteLine::amountCents).sum()).isEqualTo(rateComponent);
        assertThat(quote.lines().stream()
                .filter(line -> line.type() == QuoteLineType.DURATION_DISCOUNT)
                .mapToLong(QuoteLine::amountCents).sum()).isEqualTo(discount);
        assertThat(PriceRules.total(quote.lines())).isEqualTo(Money.ofCents(lines));
        assertThat(quote.vat()).isEqualTo(Money.ofCents(vat));
        assertThat(quote.total()).isEqualTo(Money.ofCents(total));
    }

    @Test
    void anExtraOnALongRentalDoesNotExceedItsCapAndTheDiscountLeavesItOut() {
        // 10 days from 1 May: 4500×10 = 45000; discount 4500; child seat × 2: min(500×10, 2500) × 2 = 5000;
        // GPS × 1: min(700×10, 3500) = 3500; coverage 1200×10 = 12000;
        // 45000 − 4500 + 5000 + 3500 + 12000 = 61000; VAT 14030; total 75030
        Quote quote = quote(4500, Instant.parse("2026-05-01T09:00:00Z"), 10,
                List.of(new ExtraChoice("CHILD_SEAT", 2), new ExtraChoice("GPS", 1)));

        assertThat(quote.lines()).extracting(QuoteLine::type, QuoteLine::description, QuoteLine::amountCents)
                .containsExactly(
                        tuple(QuoteLineType.BASE_RATE, "Daily rate, 10 days at 45.00 EUR per day", 45000L),
                        tuple(QuoteLineType.DURATION_DISCOUNT, "Duration discount, 10% of 450.00 EUR", 4500L),
                        tuple(QuoteLineType.EXTRA,
                                "Child seat × 2, 10 days at 5.00 EUR per day, capped at 25.00 EUR", 5000L),
                        tuple(QuoteLineType.EXTRA,
                                "GPS navigator × 1, 10 days at 7.00 EUR per day, capped at 35.00 EUR", 3500L),
                        tuple(QuoteLineType.COVERAGE, "MEDIUM coverage, 10 days at 12.00 EUR per day", 12000L));
        assertThat(quote.vat()).isEqualTo(Money.ofCents(14030));
        assertThat(quote.total()).isEqualTo(Money.ofCents(75030));
    }

    @Test
    void anExtraBelowItsCapIsChargedPerDay() {
        // GPS × 1, 3 days: 700×3 = 2100, below the cap of 3500
        Quote quote = quote(4500, Instant.parse("2026-05-01T09:00:00Z"), 3, List.of(new ExtraChoice("GPS", 1)));

        assertThat(quote.lines()).filteredOn(line -> line.type() == QuoteLineType.EXTRA)
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.amountCents()).isEqualTo(2100L);
                    assertThat(line.description()).isEqualTo("GPS navigator × 1, 3 days at 7.00 EUR per day");
                });
    }

    @Test
    void anExtraThatIsNotOfferedOrChosenTwiceIsRejected() {
        assertThatThrownBy(() -> quote(4500, PICKUP, 3, List.of(new ExtraChoice("SNOW_CHAINS", 1))))
                .isInstanceOf(UnknownExtraException.class);
        assertThatThrownBy(() -> quote(4500, PICKUP, 3,
                List.of(new ExtraChoice("GPS", 1), new ExtraChoice("GPS", 2))))
                .isInstanceOf(DuplicateCodeException.class);
    }

    @Test
    void theExcessAndTheDepositAreThoseOfTheCoverageChosen() {
        Coverage full = Coverage.of(CoverageCode.FULL, Money.ofCents(2500), Money.ZERO, Money.ofCents(20000));
        PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);
        RentalRequest rental = new RentalRequest("ECMR", "CMP", "CMP", PICKUP, PICKUP.plus(Duration.ofDays(2)),
                LocalDate.of(2026, 7, 1), DriverAgeBand.STANDARD, CoverageCode.FULL, List.of());

        Quote quote = Quote.issue(UUID.randomUUID(), null, rental,
                new Prices(RateCard.create(economy, Money.ofCents(4500), NOW), full, FEES, List.of(), EXTRAS, FUEL),
                false, NOW);

        assertThat(quote.coverage()).isEqualTo(CoverageCode.FULL);
        assertThat(quote.excess()).isEqualTo(Money.ZERO);
        assertThat(quote.securityDeposit()).isEqualTo(Money.ofCents(20000));
    }

    private static Quote quote(
            long rate, int days, CoverageCode coverage, String pickup, String dropOff, DriverAgeBand band,
            List<Fee> fees) {
        return quote(rate, PICKUP, days, coverage, pickup, dropOff, band, fees, List.of(), List.of());
    }

    private static Quote quote(
            long rate, Instant pickupAt, int days, CoverageCode coverage, String pickup, String dropOff,
            DriverAgeBand band, List<Fee> fees, List<Season> seasons, List<ExtraChoice> extras) {
        PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);
        RentalRequest rental = new RentalRequest("ECMR", pickup, dropOff, pickupAt,
                pickupAt.plus(Duration.ofDays(days)), LocalDate.ofInstant(pickupAt, ZoneOffset.UTC), band, coverage,
                extras);
        Prices prices = new Prices(RateCard.create(economy, Money.ofCents(rate), NOW), coverages(coverage), fees,
                seasons, EXTRAS, FUEL);
        return Quote.issue(UUID.randomUUID(), null, rental, prices, "OPO".equals(pickup) || "OPO".equals(dropOff), NOW);
    }

    private static Quote quote(long rate, Instant pickupAt, int days, List<ExtraChoice> extras) {
        return quote(rate, pickupAt, days, CoverageCode.MEDIUM, "CMP", "CMP", DriverAgeBand.STANDARD, FEES, SEASONS,
                extras);
    }

    private static Coverage coverages(CoverageCode code) {
        long pricePerDay = switch (code) {
            case BASIC -> 0;
            case MEDIUM -> 1200;
            case FULL -> 2500;
        };
        return Coverage.of(code, Money.ofCents(pricePerDay), Money.ofCents(100000), Money.ofCents(60000));
    }
}
