package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * Line of a quote, rounded once to the cent (ADR-14).
 *
 * @param type        what the line charges or discounts
 * @param description detail shown to the customer
 * @param amountCents amount of the line, in cents
 */
@Embeddable
public record QuoteLine(
        @Enumerated(EnumType.STRING) @Column(name = "type", nullable = false) QuoteLineType type,
        @Column(name = "description", nullable = false) String description,
        @Column(name = "amount_cents", nullable = false) long amountCents) {

    /**
     * Creates a line.
     *
     * @param type        what the line charges
     * @param description detail shown to the customer
     * @param amount      amount of the line
     * @return the line
     */
    public static QuoteLine of(QuoteLineType type, String description, Money amount) {
        return new QuoteLine(type, description, amount.cents());
    }

    public Money amount() {
        return Money.ofCents(amountCents);
    }
}
