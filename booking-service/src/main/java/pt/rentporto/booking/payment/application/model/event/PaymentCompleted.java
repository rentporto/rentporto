package pt.rentporto.booking.payment.application.model.event;

import java.util.UUID;

/**
 * The prepayment of a reservation was charged. Published by the payment module (ADR-29); the reservation module
 * confirms the reservation (ADR-06).
 *
 * @param paymentId     payment identifier
 * @param reservationId reservation paid
 * @param amountCents   amount charged, in cents
 */
public record PaymentCompleted(UUID paymentId, UUID reservationId, long amountCents) {
}
