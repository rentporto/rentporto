package pt.rentporto.booking.payment.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentTest {

    private static final Instant NOW = Instant.parse("2027-01-10T10:00:00.123456789Z");

    @Test
    void aPrepaymentGetsOneAnswer() {
        Payment payment = prepayment();

        assertThat(payment.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.succeed("sim_ch_1", NOW)).isTrue();
        assertThat(payment.fail("CARD_DECLINED", NOW)).isFalse();
        assertThat(payment.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.providerReference()).isEqualTo("sim_ch_1");
        assertThat(payment.completedAt()).isEqualTo(Instant.parse("2027-01-10T10:00:00.123456Z"));
    }

    @Test
    void aRefundGivesBackAllOrPartOfAPrepaymentThatSucceededToTheSameCard() {
        Payment prepayment = prepayment();
        prepayment.succeed("sim_ch_1", NOW);

        Payment full = Payment.refund(UUID.randomUUID(), prepayment, 30000, "RESERVATION_EXPIRED", NOW);
        Payment partial = Payment.refund(UUID.randomUUID(), prepayment, 20000, "RESERVATION_CANCELLED", NOW);

        assertThat(full.type()).isEqualTo(PaymentType.REFUND);
        assertThat(full.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(full.refundOf()).isEqualTo(prepayment.id());
        assertThat(full.reservationId()).isEqualTo(prepayment.reservationId());
        assertThat(full.customerId()).isEqualTo(prepayment.customerId());
        assertThat(full.paymentMethodId()).isEqualTo("card_ok");
        assertThat(full.amountCents()).isEqualTo(30000);
        assertThat(partial.amountCents()).isEqualTo(20000);
        assertThat(partial.refundReason()).isEqualTo("RESERVATION_CANCELLED");
    }

    @Test
    void onlyAPrepaymentThatSucceededCanBeRefundedAndOnlyWithinItsAmount() {
        Payment pending = prepayment();
        Payment failed = prepayment();
        failed.fail("CARD_DECLINED", NOW);
        Payment succeeded = prepayment();
        succeeded.succeed("sim_ch_1", NOW);
        Payment refund = Payment.refund(UUID.randomUUID(), succeeded, 1000, "NO_SHOW", NOW);
        refund.succeed("sim_rf_1", NOW);

        for (Payment payment : new Payment[] {pending, failed, refund}) {
            assertThatThrownBy(() -> Payment.refund(UUID.randomUUID(), payment, 1000, "NO_SHOW", NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> Payment.refund(UUID.randomUUID(), succeeded, 30001, "NO_SHOW", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Payment.refund(UUID.randomUUID(), succeeded, 0, "NO_SHOW", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyARefundTheProviderDidNotAnswerIsSentAgain() {
        Payment prepayment = prepayment();
        prepayment.succeed("sim_ch_1", NOW);
        Payment unanswered = Payment.refund(UUID.randomUUID(), prepayment, 1000, "NO_SHOW", NOW);
        unanswered.fail(Payment.PROVIDER_UNAVAILABLE, NOW);
        Payment declined = Payment.refund(UUID.randomUUID(), prepayment, 1000, "NO_SHOW", NOW);
        declined.fail("CARD_DECLINED", NOW);
        Payment failedCharge = prepayment();
        failedCharge.fail(Payment.PROVIDER_UNAVAILABLE, NOW);

        assertThat(unanswered.retry()).isTrue();
        assertThat(unanswered.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(unanswered.failureReason()).isNull();
        assertThat(unanswered.retry()).isFalse();
        assertThat(declined.retry()).isFalse();
        assertThat(failedCharge.retry()).isFalse();
    }

    @Test
    void aDepositIsHeldOnTheCardOfAPrepaymentThatSucceeded() {
        Payment prepayment = prepayment();
        UUID rental = UUID.randomUUID();
        assertThatThrownBy(() -> Payment.deposit(UUID.randomUUID(), prepayment, rental, 100000, "key", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        prepayment.succeed("sim_ch_1", NOW);

        Payment deposit = Payment.deposit(UUID.randomUUID(), prepayment, rental, 100000, "deposit-1", NOW);

        assertThat(deposit.type()).isEqualTo(PaymentType.DEPOSIT);
        assertThat(deposit.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(deposit.amountCents()).isEqualTo(100000);
        assertThat(deposit.paymentMethodId()).isEqualTo("card_ok");
        assertThat(deposit.reservationId()).isEqualTo(prepayment.reservationId());
        assertThat(deposit.customerId()).isEqualTo(prepayment.customerId());
        assertThat(deposit.rentalId()).isEqualTo(rental);
        assertThat(deposit.idempotencyKey()).isEqualTo("deposit-1");
        assertThat(deposit.attemptedAt()).isEqualTo(deposit.createdAt());
        assertThatThrownBy(() -> Payment.deposit(UUID.randomUUID(), prepayment, rental, 0, "key", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDepositDeclinedUnansweredOrAbandonedIsSentAgainButNotOneHeldOrWaiting() {
        Payment prepayment = prepayment();
        prepayment.succeed("sim_ch_1", NOW);
        Duration timeout = Duration.ofSeconds(5);
        Payment declined = deposit(prepayment);
        declined.fail("CARD_DECLINED", NOW);
        Payment unanswered = deposit(prepayment);
        unanswered.fail(Payment.PROVIDER_UNAVAILABLE, NOW);
        Payment held = deposit(prepayment);
        held.succeed("sim_dp_1", NOW);
        Payment waiting = deposit(prepayment);
        Instant later = NOW.plusSeconds(60);

        assertThat(declined.retryDeposit(later, timeout)).isTrue();
        assertThat(declined.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(declined.failureReason()).isNull();
        assertThat(declined.completedAt()).isNull();
        assertThat(declined.attemptedAt()).isEqualTo(later.truncatedTo(ChronoUnit.MICROS));
        assertThat(unanswered.retryDeposit(later, timeout)).isTrue();
        assertThat(held.retryDeposit(later, timeout)).isFalse();
        assertThat(waiting.retryDeposit(NOW.plusSeconds(4), timeout)).isFalse();
        assertThat(waiting.retryDeposit(NOW.plusSeconds(6), timeout)).isTrue();
        assertThat(prepayment.retryDeposit(later, timeout)).isFalse();
    }

    @Test
    void aHeldDepositIsSettledByACaptureUpToItReleasingTheRestAndAChargeAboveIt() {
        Payment prepayment = prepayment();
        prepayment.succeed("sim_ch_1", NOW);
        Payment deposit = deposit(prepayment);
        assertThatThrownBy(() -> Payment.capture(UUID.randomUUID(), deposit, 0, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        deposit.succeed("sim_dp_1", NOW);

        Payment capture = Payment.capture(UUID.randomUUID(), deposit, 30000, NOW);
        Payment nothing = Payment.capture(UUID.randomUUID(), deposit, 0, NOW);
        Payment extra = Payment.extraCharge(UUID.randomUUID(), deposit, 5000, NOW);

        assertThat(capture.type()).isEqualTo(PaymentType.CAPTURE);
        assertThat(capture.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(capture.settles()).isEqualTo(deposit.id());
        assertThat(capture.rentalId()).isEqualTo(deposit.rentalId());
        assertThat(capture.paymentMethodId()).isEqualTo("card_ok");
        assertThat(capture.amountCents()).isEqualTo(30000);
        assertThat(capture.releasedCents()).isEqualTo(70000);
        assertThat(nothing.releasedCents()).isEqualTo(100000);
        assertThat(extra.type()).isEqualTo(PaymentType.EXTRA_CHARGE);
        assertThat(extra.settles()).isEqualTo(deposit.id());
        assertThat(extra.releasedCents()).isZero();
        assertThatThrownBy(() -> Payment.capture(UUID.randomUUID(), deposit, 100001, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Payment.extraCharge(UUID.randomUUID(), deposit, 0, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Payment.capture(UUID.randomUUID(), prepayment, 0, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDepositIsSettledOnceAndOnlyAnAnswerCountsAsFinal() {
        Payment prepayment = prepayment();
        prepayment.succeed("sim_ch_1", NOW);
        Payment deposit = deposit(prepayment);
        assertThat(deposit.markSettled(NOW)).isFalse();
        deposit.succeed("sim_dp_1", NOW);
        Payment approved = Payment.capture(UUID.randomUUID(), deposit, 1000, NOW);
        approved.succeed("sim_cp_1", NOW);
        Payment declined = Payment.extraCharge(UUID.randomUUID(), deposit, 1000, NOW);
        declined.fail("CARD_DECLINED", NOW);
        Payment unanswered = Payment.extraCharge(UUID.randomUUID(), deposit, 1000, NOW);
        unanswered.fail(Payment.PROVIDER_UNAVAILABLE, NOW);
        Payment pending = Payment.capture(UUID.randomUUID(), deposit, 1000, NOW);

        assertThat(approved.answered()).isTrue();
        assertThat(declined.answered()).isTrue();
        assertThat(unanswered.answered()).isFalse();
        assertThat(pending.answered()).isFalse();
        assertThat(declined.retry()).isFalse();
        assertThat(unanswered.retry()).isTrue();
        assertThat(deposit.markSettled(NOW)).isTrue();
        assertThat(deposit.settledAt()).isNotNull();
        assertThat(deposit.markSettled(NOW)).isFalse();
    }

    private static Payment deposit(Payment prepayment) {
        return Payment.deposit(UUID.randomUUID(), prepayment, UUID.randomUUID(), 100000, "key", NOW);
    }

    private static Payment prepayment() {
        return Payment.prepayment(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 30000, "card_ok", NOW);
    }
}
