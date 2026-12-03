package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Extra chosen in a quote, at the price of the price list when the quote was issued.
 *
 * @param code             extra code, e.g. {@code CHILD_SEAT}
 * @param pricePerDayCents price per 24-hour day, in cents
 * @param capCents         maximum charged per unit for the whole rental, in cents
 * @param quantity         how many units
 */
@Embeddable
public record ContractExtra(
        @Column(name = "code", nullable = false) String code,
        @Column(name = "price_per_day_cents", nullable = false) long pricePerDayCents,
        @Column(name = "cap_cents", nullable = false) long capCents,
        @Column(name = "quantity", nullable = false) int quantity) {

    /**
     * The terms of an extra chosen.
     *
     * @param extra    extra of the price list
     * @param quantity how many units
     * @return the terms
     */
    public static ContractExtra of(Extra extra, int quantity) {
        return new ContractExtra(extra.code(), extra.pricePerDay().cents(), extra.cap().cents(), quantity);
    }

    public Money pricePerDay() {
        return Money.ofCents(pricePerDayCents);
    }

    public Money cap() {
        return Money.ofCents(capCents);
    }
}
