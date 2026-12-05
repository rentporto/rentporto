package pt.rentporto.booking.reservation.application.model.event;

import java.util.UUID;

/**
 * A reservation was created and its prepayment must be charged. It is stored in the event publication registry in the
 * transaction that creates the reservation, and handled by the payment module after the commit (ADR-06, ADR-29,
 * ADR-31).
 *
 * @param reservationId   reservation in {@code PENDING_PAYMENT}
 * @param customerId      customer who booked
 * @param amountCents     prepayment, in cents
 * @param paymentMethodId test card to charge (ADR-29)
 */
public record ReservationPaymentRequested(
        UUID reservationId, UUID customerId, long amountCents, String paymentMethodId) {
}
