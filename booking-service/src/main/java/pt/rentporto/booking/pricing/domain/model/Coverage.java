package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Insurance coverage: a price per day, the excess the customer pays at most for damages and the deposit held on the
 * card at pick-up.
 */
@Entity
@Table(schema = "pricing", name = "coverages")
public class Coverage {

    @Id
    @Enumerated(EnumType.STRING)
    private CoverageCode code;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "price_per_day_cents", nullable = false))
    private Money pricePerDay;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "excess_cents", nullable = false))
    private Money excess;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "deposit_cents", nullable = false))
    private Money deposit;

    protected Coverage() {
    }

    public Coverage(CoverageCode code, Money pricePerDay, Money excess, Money deposit) {
        this.code = Objects.requireNonNull(code, "code");
        this.pricePerDay = Objects.requireNonNull(pricePerDay, "pricePerDay");
        this.excess = Objects.requireNonNull(excess, "excess");
        this.deposit = Objects.requireNonNull(deposit, "deposit");
    }

    public CoverageCode code() {
        return code;
    }

    public Money pricePerDay() {
        return pricePerDay;
    }

    public Money excess() {
        return excess;
    }

    public Money deposit() {
        return deposit;
    }
}
