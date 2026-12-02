package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Objects;

/**
 * Extra agreed in the quote that was booked.
 *
 * @param code        code of the extra
 * @param pricePerDay price per day of all its units
 * @param cap         maximum for the whole rental
 */
@Embeddable
public record ContractExtra(
        @Column(name = "code", nullable = false) String code,
        @AttributeOverride(name = "cents", column = @Column(name = "price_per_day_cents", nullable = false))
        Money pricePerDay,
        @AttributeOverride(name = "cents", column = @Column(name = "cap_cents", nullable = false))
        Money cap) {

    public ContractExtra {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(pricePerDay, "pricePerDay");
        Objects.requireNonNull(cap, "cap");
    }
}
