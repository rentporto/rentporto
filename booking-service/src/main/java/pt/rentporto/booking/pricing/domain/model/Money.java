package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Amount in euro, in cents; never negative. Fractions of a cent are rounded once, half up (ADR-14).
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

    /**
     * Rounds an exact amount to the cent, half up.
     *
     * @param cents exact amount, in cents
     * @return the rounded amount
     */
    public static Money rounding(BigDecimal cents) {
        return new Money(cents.setScale(0, RoundingMode.HALF_UP).longValueExact());
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(cents, other.cents));
    }

    public Money minus(Money other) {
        return new Money(Math.subtractExact(cents, other.cents));
    }

    public Money times(long factor) {
        return new Money(Math.multiplyExact(cents, factor));
    }

    /**
     * Multiplies by a factor and rounds the result once.
     *
     * @param factor e.g. a season multiplier or a percentage
     * @return the rounded amount
     */
    public Money times(BigDecimal factor) {
        return rounding(BigDecimal.valueOf(cents).multiply(factor));
    }

    public Money min(Money other) {
        return cents <= other.cents ? this : other;
    }

    @Override
    public String toString() {
        return "€" + BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
