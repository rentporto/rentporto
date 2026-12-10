package pt.rentporto.booking.payment.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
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

    private static Payment prepayment() {
        return Payment.prepayment(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 30000, "card_ok", NOW);
    }
}
