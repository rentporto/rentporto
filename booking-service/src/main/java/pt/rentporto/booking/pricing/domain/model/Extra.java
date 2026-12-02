package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import pt.rentporto.booking.pricing.domain.exception.InvalidExtraException;

/**
 * Extra a customer can add to a rental, charged per day up to a cap.
 */
@Entity
@Table(name = "extras", schema = "pricing")
public class Extra implements PriceListEntry {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "price_per_day_cents", nullable = false)
    private long pricePerDayCents;

    @Column(name = "cap_cents", nullable = false)
    private long capCents;

    protected Extra() {
    }

    /**
     * Creates an extra.
     *
     * @param code        extra code, e.g. {@code CHILD_SEAT}
     * @param name        name shown to the customer
     * @param pricePerDay price per 24-hour day
     * @param cap         maximum charged for the whole rental; not below the price of one day
     * @return the extra
     * @throws InvalidExtraException if the cap is below the price of one day
     */
    public static Extra of(String code, String name, Money pricePerDay, Money cap) {
        Extra extra = new Extra();
        extra.code = Objects.requireNonNull(code, "code").strip();
        extra.name = Objects.requireNonNull(name, "name").strip();
        extra.pricePerDayCents = Objects.requireNonNull(pricePerDay, "pricePerDay").cents();
        extra.capCents = Objects.requireNonNull(cap, "cap").cents();
        if (extra.capCents < extra.pricePerDayCents) {
            throw new InvalidExtraException(extra.code);
        }
        return extra;
    }

    @Override
    public String key() {
        return code;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public Money pricePerDay() {
        return Money.ofCents(pricePerDayCents);
    }

    public Money cap() {
        return Money.ofCents(capCents);
    }
}
