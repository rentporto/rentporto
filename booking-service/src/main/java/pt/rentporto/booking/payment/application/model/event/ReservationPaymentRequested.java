package pt.rentporto.booking.payment.application.model.event;

import java.util.UUID;

/**
 * A reservation was created and its prepayment must be charged: the {@code ChargePayment} of the saga. The reservation
 * module publishes it in the transaction that creates the reservation, the event publication registry stores it, and
 * the payment module handles it after the commit (ADR-06, ADR-29, ADR-31).
 *
 * @param reservationId   reservation in {@code PENDING_PAYMENT}
 * @param customerId      customer who booked
 * @param amountCents     prepayment, in cents
 * @param paymentMethodId test card to charge (ADR-29)
 */
public record ReservationPaymentRequested(
        UUID reservationId, UUID customerId, long amountCents, String paymentMethodId) {
}
