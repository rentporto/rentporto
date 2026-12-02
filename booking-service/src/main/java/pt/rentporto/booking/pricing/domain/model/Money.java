package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/**
 * Amount in euro, in cents; never negative.
 *
 * @param cents amount in cents, e.g. {@code 4500} for €45.00
 */
@Embeddable
public record Money(@Column(name = "cents", nullable = false) long cents) {

    /** No amount. */
    public static final Money ZERO = new Money(0);

    public Money {
        if (cents < 0) {
            throw new IllegalArgumentException("cents must be >= 0, was " + cents);
        }
    }

    /**
     * Creates an amount.
     *
     * @param cents amount in cents
     * @return the amount
     */
    public static Money ofCents(long cents) {
        return new Money(cents);
    }

    @Override
    public String toString() {
        return "€" + BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
