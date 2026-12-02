package pt.rentporto.booking.pricing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.FeeBasis;
import pt.rentporto.booking.pricing.domain.model.FeeCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.QuoteLine;
import pt.rentporto.booking.pricing.domain.model.QuoteLineType;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;

/**
 * The mandatory rules of the price, checked against totals calculated by hand, with the starting price list: airport
 * fee €25.00 per rental, one-way fee €40.00 per rental, young driver fee €10.00 per day, coverages BASIC €0.00,
 * MEDIUM €12.00 and FULL €25.00 per day. OPO is the only airport station.
 */
class PriceRulesTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2026-07-01T09:00:00Z");

    private static final List<Fee> FEES = List.of(
            Fee.of(FeeCode.AIRPORT, Money.ofCents(2500), FeeBasis.RENTAL),
            Fee.of(FeeCode.ONE_WAY, Money.ofCents(4000), FeeBasis.RENTAL),
            Fee.of(FeeCode.YOUNG_DRIVER, Money.ofCents(1000), FeeBasis.DAY));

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

    private static Quote quote(
            long rate, int days, CoverageCode coverage, String pickup, String dropOff, DriverAgeBand band,
            List<Fee> fees) {
        PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);
        RentalRequest rental = new RentalRequest("ECMR", pickup, dropOff, PICKUP, PICKUP.plus(Duration.ofDays(days)),
                band, coverage);
        return Quote.issue(UUID.randomUUID(), null, rental, RateCard.create(economy, Money.ofCents(rate), NOW),
                coverages(coverage), fees, "OPO".equals(pickup) || "OPO".equals(dropOff), NOW);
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
