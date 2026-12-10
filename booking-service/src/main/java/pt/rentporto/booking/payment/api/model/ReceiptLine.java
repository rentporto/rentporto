package pt.rentporto.booking.payment.api.model;

import pt.rentporto.events.Money;

/**
 * Line of a receipt.
 *
 * @param type        what the payment is for; a {@code REFUND} is subtracted from the total
 * @param description what was charged or refunded
 * @param amount      amount charged or refunded
 */
public record ReceiptLine(PaymentType type, String description, Money amount) {
}
