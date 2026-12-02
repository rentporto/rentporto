package pt.rentporto.booking.pricing.domain.model;

import java.util.Objects;

/**
 * Extra a customer adds to a rental.
 *
 * @param code     extra code, e.g. {@code CHILD_SEAT}
 * @param quantity how many units; at least one
 */
public record ExtraChoice(String code, int quantity) {

    public ExtraChoice {
        Objects.requireNonNull(code, "code");
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity must be >= 1, was " + quantity);
        }
    }
}
