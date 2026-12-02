package pt.rentporto.booking.reservation.application.model.event;

import java.util.UUID;

/**
 * Internal event: a reservation was created and its prepayment must be charged. It is stored in the publication
 * registry in the transaction of the reservation and handled by the payment module after the commit (ADR-06, ADR-31).
 *
 * @param reservationId   reservation in {@code PENDING_PAYMENT}
 * @param customerId      customer who booked
 * @param amountCents     prepayment, in cents
 * @param paymentMethodId card to charge
 */
public record ReservationPaymentRequested(
        UUID reservationId, UUID customerId, long amountCents, String paymentMethodId) {
}
