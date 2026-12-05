package pt.rentporto.booking.payment.application.model.event;

import java.util.UUID;

/**
 * A payment must be refunded, fully or in part. Published by the reservation module, for instance when the payment
 * of a reservation completes after it expired (RP-31); handled by the payment module, which records the refund with
 * the provider (ADR-29).
 *
 * @param paymentId     payment to refund
 * @param reservationId reservation it paid
 * @param amountCents   amount to refund, in cents
 * @param reason        why, e.g. {@code RESERVATION_EXPIRED}
 */
public record RefundPayment(UUID paymentId, UUID reservationId, long amountCents, String reason) {
}
