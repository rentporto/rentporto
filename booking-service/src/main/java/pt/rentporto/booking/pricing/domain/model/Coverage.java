package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Insurance coverage a customer can choose, with the excess and the security deposit it implies.
 */
@Entity
@Table(name = "coverages", schema = "pricing")
public class Coverage implements PriceListEntry {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "code")
    private CoverageCode code;

    @Column(name = "price_per_day_cents", nullable = false)
    private long pricePerDayCents;

    @Column(name = "excess_cents", nullable = false)
    private long excessCents;

    @Column(name = "deposit_cents", nullable = false)
    private long depositCents;

    protected Coverage() {
    }

    /**
     * Creates a coverage.
     *
     * @param code        coverage code
     * @param pricePerDay price per 24-hour day
     * @param excess      maximum the customer pays for damages
     * @param deposit     security deposit held on the card at pick-up
     * @return the coverage
     */
    public static Coverage of(CoverageCode code, Money pricePerDay, Money excess, Money deposit) {
        Coverage coverage = new Coverage();
        coverage.code = Objects.requireNonNull(code, "code");
        coverage.pricePerDayCents = Objects.requireNonNull(pricePerDay, "pricePerDay").cents();
        coverage.excessCents = Objects.requireNonNull(excess, "excess").cents();
        coverage.depositCents = Objects.requireNonNull(deposit, "deposit").cents();
        return coverage;
    }

    @Override
    public String key() {
        return code.name();
    }

    public CoverageCode code() {
        return code;
    }

    public Money pricePerDay() {
        return Money.ofCents(pricePerDayCents);
    }

    public Money excess() {
        return Money.ofCents(excessCents);
    }

    public Money deposit() {
        return Money.ofCents(depositCents);
    }
}
