package pt.rentporto.booking.pricing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2026-07-01T09:00:00Z");

    private final PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);
    private final Coverage medium =
            Coverage.of(CoverageCode.MEDIUM, Money.ofCents(1200), Money.ofCents(100000), Money.ofCents(60000));

    @Test
    void theBaseRateIsTheDailyRateTimesTheDaysAndTheVatIsRoundedOnceOnTheSum() {
        Quote quote = issue(RateCard.create(economy, Money.ofCents(4555), NOW), PICKUP.plus(Duration.ofDays(3)));

        assertThat(quote.rentalDays()).isEqualTo(3);
        assertThat(quote.lines()).singleElement().satisfies(line -> {
            assertThat(line.type()).isEqualTo(QuoteLineType.BASE_RATE);
            assertThat(line.amount()).isEqualTo(Money.ofCents(13665));
            assertThat(line.description()).isEqualTo("3 days at 45.55 EUR per day");
        });
        assertThat(quote.vat()).isEqualTo(Money.ofCents(3143));
        assertThat(quote.total()).isEqualTo(Money.ofCents(16808));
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
                RateCard.create(economy, Money.ofCents(4500), NOW), medium, NOW);

        assertThat(quote.issuedWith("key-1")).isTrue();
        assertThat(quote.issuedWith("key-2")).isFalse();
        assertThat(quote.issuedWith(null)).isFalse();
    }

    @Test
    void aReturnBeforeThePickUpIsRejected() {
        assertThatThrownBy(() -> rental(PICKUP)).isInstanceOf(IllegalArgumentException.class);
    }

    private Quote issue(RateCard rateCard, Instant returnAt) {
        return Quote.issue(UUID.randomUUID(), null, rental(returnAt), rateCard, medium, NOW);
    }

    private static RentalRequest rental(Instant returnAt) {
        return new RentalRequest("ECMR", "OPO", "OPO", PICKUP, returnAt, DriverAgeBand.STANDARD, CoverageCode.MEDIUM);
    }
}
