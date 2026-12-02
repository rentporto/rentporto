package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.Objects;

/**
 * Line of a quote, rounded once to the cent. The duration discount is subtracted; every other line is added.
 *
 * @param type        what the line charges or discounts
 * @param description detail shown to the customer
 * @param amount      amount of the line
 */
@Embeddable
public record PriceLine(
        @Enumerated(EnumType.STRING) @Column(name = "type", nullable = false) PriceLineType type,
        @Column(name = "description", nullable = false) String description,
        @AttributeOverride(name = "cents", column = @Column(name = "amount_cents", nullable = false)) Money amount) {

    public PriceLine {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(amount, "amount");
    }

    public boolean discount() {
        return type == PriceLineType.DURATION_DISCOUNT;
    }
}
