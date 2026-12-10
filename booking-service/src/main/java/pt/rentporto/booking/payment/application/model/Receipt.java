package pt.rentporto.booking.payment.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import pt.rentporto.booking.payment.domain.model.PaymentType;

/**
 * Receipt of what a customer paid for a reservation, from its payments that succeeded (ADR-46).
 *
 * @param reservationId reservation, also the identifier of the receipt
 * @param lines         the payments charged and refunded, in the order they were completed
 * @param vatCents      VAT included in the total, in cents
 * @param totalCents    what was charged less what was refunded, VAT included, in cents
 * @param issuedAt      when the last of its payments was completed
 */
public record Receipt(UUID reservationId, List<Line> lines, long vatCents, long totalCents, Instant issuedAt) {

    /**
     * A payment on the receipt.
     *
     * @param type        what the payment is for; a {@code REFUND} is subtracted from the total
     * @param description what was charged or refunded
     * @param amountCents amount of the payment, in cents, always positive
     */
    public record Line(PaymentType type, String description, long amountCents) {
    }
}
