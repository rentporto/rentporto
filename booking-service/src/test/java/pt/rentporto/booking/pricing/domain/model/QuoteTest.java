package pt.rentporto.booking.pricing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2026-07-01T09:00:00Z");

    private static final FuelCharges FUEL = new FuelCharges(Money.ofCents(215), Money.ofCents(2500));

    private final PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);
    private final Coverage medium =
            Coverage.of(CoverageCode.MEDIUM, Money.ofCents(1200), Money.ofCents(100000), Money.ofCents(60000));

    @Test
    void theVatIsRoundedOnceOnTheSumOfTheLines() {
        // 4555×3 + 1200×3 = 13665 + 3600 = 17265; VAT 3970.95 → 3971; total 21236
        Quote quote = issue(RateCard.create(economy, Money.ofCents(4555), NOW), PICKUP.plus(Duration.ofDays(3)));

        assertThat(quote.rentalDays()).isEqualTo(3);
        assertThat(quote.lines()).extracting(QuoteLine::amountCents).containsExactly(13665L, 3600L);
        assertThat(quote.vat()).isEqualTo(Money.ofCents(3971));
        assertThat(quote.total()).isEqualTo(Money.ofCents(21236));
    }

    @Test
    void oneDayIsTheTotalDividedByTheDaysRoundedOnce() {
        // 21236 / 3 = 7078.67 → 7079
        Quote quote = issue(RateCard.create(economy, Money.ofCents(4555), NOW), PICKUP.plus(Duration.ofDays(3)));

        assertThat(quote.oneDay()).isEqualTo(Money.ofCents(7079));
    }

    @Test
    void theQuoteTakesTheExcessAndDepositOfTheCoverageAndExpiresAfterFifteenMinutes() {
        Quote quote = issue(RateCard.create(economy, Money.ofCents(4500), NOW), PICKUP.plus(Duration.ofDays(1)));

        assertThat(quote.excess()).isEqualTo(Money.ofCents(100000));
        assertThat(quote.securityDeposit()).isEqualTo(Money.ofCents(60000));
        assertThat(quote.issuedAt()).isEqualTo(NOW);
        assertThat(quote.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(quote.coverage()).isEqualTo(CoverageCode.MEDIUM);
    }

    @Test
    void theContractTermsFreezeTheDailyRateTheExtrasTheCoverageAndTheFuelCharges() {
        Extra childSeat = Extra.of("CHILD_SEAT", "Child seat", Money.ofCents(500), Money.ofCents(2500));
        RentalRequest rental = new RentalRequest("ECMR", "OPO", "OPO", PICKUP, PICKUP.plus(Duration.ofDays(3)),
                LocalDate.of(2026, 7, 1), DriverAgeBand.STANDARD, CoverageCode.MEDIUM,
                List.of(new ExtraChoice("CHILD_SEAT", 2)));
        RateCard rateCard = RateCard.create(economy, Money.ofCents(4500), NOW);

        Quote quote = Quote.issue(UUID.randomUUID(), null, rental,
                new Prices(rateCard, medium, List.of(), List.of(), List.of(childSeat), FUEL), false, NOW);
        rateCard.change(Money.ofCents(9900), NOW);

        assertThat(quote.contractTerms()).isEqualTo(new ContractTerms(
                Money.ofCents(4500),
                List.of(new ContractExtra("CHILD_SEAT", 500, 2500, 2)),
                CoverageCode.MEDIUM,
                Money.ofCents(100000),
                Money.ofCents(60000),
                Money.ofCents(215),
                Money.ofCents(2500)));
    }

    @Test
    void theInstantsOfTheQuoteAreKeptToTheMicrosecondLikeTheDatabase() {
        Instant now = Instant.parse("2026-06-01T10:00:00.123456789Z");
        RentalRequest rental = new RentalRequest("ECMR", "OPO", "OPO", PICKUP.plusNanos(999),
                PICKUP.plus(Duration.ofDays(1)), LocalDate.of(2026, 7, 1), DriverAgeBand.STANDARD,
                CoverageCode.MEDIUM, List.of());

        Quote quote = Quote.issue(UUID.randomUUID(), null, rental,
                new Prices(RateCard.create(economy, Money.ofCents(4500), NOW), medium, List.of(), List.of(),
                        List.of(), FUEL),
                false, now);

        assertThat(quote.issuedAt()).isEqualTo(Instant.parse("2026-06-01T10:00:00.123456Z"));
        assertThat(quote.expiresAt()).isEqualTo(Instant.parse("2026-06-01T10:15:00.123456Z"));
        assertThat(quote.pickupAt()).isEqualTo(PICKUP);
    }

    @Test
    void aQuoteExpiresFifteenMinutesAfterItIsIssued() {
        Quote quote = issue(RateCard.create(economy, Money.ofCents(4500), NOW), PICKUP.plus(Duration.ofDays(1)));

        assertThat(quote.isExpiredAt(NOW.plus(Duration.ofMinutes(15)).minusMillis(1))).isFalse();
        assertThat(quote.isExpiredAt(NOW.plus(Duration.ofMinutes(15)))).isTrue();
    }

    @Test
    void eachStartedDayIsChargedAfterAToleranceOfFiftyNineMinutesAndAtLeastOne() {
        assertThat(Quote.rentalDays(Duration.ofMinutes(30))).isEqualTo(1);
        assertThat(Quote.rentalDays(Duration.ofDays(1))).isEqualTo(1);
        assertThat(Quote.rentalDays(Duration.ofDays(1).plusMinutes(59))).isEqualTo(1);
        assertThat(Quote.rentalDays(Duration.ofDays(1).plusMinutes(60))).isEqualTo(2);
        assertThat(Quote.rentalDays(Duration.ofDays(7))).isEqualTo(7);
    }

    @Test
    void theAgeBandOfTheDriverIsTheOneOnTheDayOfThePickUp() {
        LocalDate pickupDay = LocalDate.of(2026, 7, 1);

        assertThat(DriverAgeBand.of(LocalDate.of(2001, 7, 2), pickupDay)).isEqualTo(DriverAgeBand.UNDER_25);
        assertThat(DriverAgeBand.of(LocalDate.of(2001, 7, 1), pickupDay)).isEqualTo(DriverAgeBand.STANDARD);
    }

    @Test
    void onlyTheKeyOfTheRequestThatIssuedItRepeatsIt() {
        Quote quote = Quote.issue(UUID.randomUUID(), "key-1", rental(PICKUP.plus(Duration.ofDays(2))),
                new Prices(RateCard.create(economy, Money.ofCents(4500), NOW), medium, List.of(), List.of(),
                        List.of(), FUEL),
                false, NOW);

        assertThat(quote.issuedWith("key-1")).isTrue();
        assertThat(quote.issuedWith("key-2")).isFalse();
        assertThat(quote.issuedWith(null)).isFalse();
    }

    @Test
    void aReturnBeforeThePickUpIsRejected() {
        assertThatThrownBy(() -> rental(PICKUP)).isInstanceOf(IllegalArgumentException.class);
    }

    private Quote issue(RateCard rateCard, Instant returnAt) {
        return Quote.issue(UUID.randomUUID(), null, rental(returnAt),
                new Prices(rateCard, medium, List.of(), List.of(), List.of(), FUEL), false, NOW);
    }

    private static RentalRequest rental(Instant returnAt) {
        return new RentalRequest("ECMR", "OPO", "OPO", PICKUP, returnAt, LocalDate.of(2026, 7, 1),
                DriverAgeBand.STANDARD, CoverageCode.MEDIUM, List.of());
    }
}
