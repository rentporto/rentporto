package pt.rentporto.booking.payment.infrastructure.messaging;

import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.payment.application.port.PaymentMessages;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.Money;
import pt.rentporto.events.payment.DepositSettled;
import pt.rentporto.events.payment.PaymentFailed;
import pt.rentporto.events.payment.PaymentRefunded;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.outbox.OutboxWriter;

/**
 * Writes the messages of the payment module to the outbox, in the transaction of the payment (ADR-07).
 */
@Component
class OutboxPaymentMessages implements PaymentMessages {

    private final OutboxWriter outbox;
    private final Clock clock;

    OutboxPaymentMessages(OutboxWriter outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public void failed(Payment payment) {
        PaymentFailed event = new PaymentFailed(
                payment.id(), payment.reservationId(), payment.customerId(), payment.failureReason());
        outbox.publish(RoutingKeys.PAYMENT_FAILED, new EventEnvelope<>(UUID.randomUUID(),
                PaymentFailed.class.getSimpleName(), 1, clock.instant(), payment.reservationId().toString(), event));
    }

    @Override
    public void refunded(Payment refund) {
        PaymentRefunded event = new PaymentRefunded(
                refund.refundOf(), refund.reservationId(), refund.customerId(), Money.ofCents(refund.amountCents()));
        outbox.publish(RoutingKeys.PAYMENT_REFUNDED, new EventEnvelope<>(UUID.randomUUID(),
                PaymentRefunded.class.getSimpleName(), 1, clock.instant(), refund.reservationId().toString(), event));
    }

    @Override
    public void depositSettled(Payment deposit, long captured, long released, long outstanding) {
        DepositSettled event = new DepositSettled(deposit.rentalId(), deposit.id(), Money.ofCents(captured),
                Money.ofCents(released), Money.ofCents(outstanding));
        outbox.publish(RoutingKeys.DEPOSIT_SETTLED, new EventEnvelope<>(UUID.randomUUID(),
                DepositSettled.class.getSimpleName(), 1, clock.instant(), deposit.rentalId().toString(), event));
    }
}
