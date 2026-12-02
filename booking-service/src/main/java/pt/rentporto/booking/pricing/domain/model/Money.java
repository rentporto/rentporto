package pt.rentporto.booking.pricing.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Amount in euro, in cents. Every amount of RentPorto is in euro (ADR-14).
 *
 * @param cents amount in cents, e.g. {@code 4500} for €45.00; never negative
 */
public record Money(long cents) {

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

    /**
     * Adds an amount.
     *
     * @param other amount to add
     * @return the sum
     */
    public Money plus(Money other) {
        return new Money(Math.addExact(cents, other.cents));
    }

    /**
     * Multiplies the amount, rounding once to the cent with {@code HALF_UP} (ADR-14).
     *
     * @param factor non-negative factor, e.g. the number of days or the VAT rate
     * @return the rounded product
     */
    public Money times(BigDecimal factor) {
        return new Money(BigDecimal.valueOf(cents).multiply(factor).setScale(0, RoundingMode.HALF_UP).longValueExact());
    }

    public boolean isZero() {
        return cents == 0;
    }
}
