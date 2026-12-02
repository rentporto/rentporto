package pt.rentporto.booking.pricing.domain.model;

import java.util.Objects;

/**
 * Extra chosen by the customer.
 *
 * @param code     code of the extra
 * @param quantity units; at least one
 */
public record ExtraChoice(String code, int quantity) {

    public ExtraChoice {
        Objects.requireNonNull(code, "code");
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity must be >= 1, was " + quantity);
        }
    }
}
