package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Extra a customer can add to a rental, e.g. a child seat. It costs a price per day, up to a cap for the whole rental.
 */
@Entity
@Table(schema = "pricing", name = "extras")
public class Extra {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "price_per_day_cents", nullable = false))
    private Money pricePerDay;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "cap_cents", nullable = false))
    private Money cap;

    protected Extra() {
    }

    public Extra(String code, String name, Money pricePerDay, Money cap) {
        this.code = Objects.requireNonNull(code, "code");
        this.name = Objects.requireNonNull(name, "name");
        this.pricePerDay = Objects.requireNonNull(pricePerDay, "pricePerDay");
        this.cap = Objects.requireNonNull(cap, "cap");
    }

    /**
     * What one unit of the extra costs on a rental: the price per day, up to the cap.
     *
     * @param days days charged
     * @return the amount
     */
    public Money charge(int days) {
        return pricePerDay.times(days).min(cap);
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public Money pricePerDay() {
        return pricePerDay;
    }

    public Money cap() {
        return cap;
    }
}
