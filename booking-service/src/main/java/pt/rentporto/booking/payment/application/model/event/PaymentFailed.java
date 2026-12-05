package pt.rentporto.booking.payment.application.model.event;

import java.util.UUID;

/**
 * The prepayment of a reservation could not be charged. Published by the payment module (ADR-29); the reservation
 * module marks the reservation {@code PAYMENT_FAILED} and releases its capacity (ADR-06).
 *
 * @param paymentId     payment identifier
 * @param reservationId reservation that was not paid
 * @param reason        why, e.g. {@code CARD_DECLINED}, {@code UNKNOWN_CARD} or {@code PROVIDER_UNAVAILABLE}
 */
public record PaymentFailed(UUID paymentId, UUID reservationId, String reason) {
}
