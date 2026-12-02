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
 * Fee added to a quote when it applies: at the airport, on a one-way rental or for a young driver.
 */
@Entity
@Table(schema = "pricing", name = "fees")
public class Fee {

    @Id
    @Enumerated(EnumType.STRING)
    private FeeCode code;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "amount_cents", nullable = false))
    private Money amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FeeBasis per;

    protected Fee() {
    }

    public Fee(FeeCode code, Money amount, FeeBasis per) {
        this.code = Objects.requireNonNull(code, "code");
        this.amount = Objects.requireNonNull(amount, "amount");
        this.per = Objects.requireNonNull(per, "per");
    }

    /**
     * What the fee costs on a rental.
     *
     * @param days days charged
     * @return the amount, per day or once
     */
    public Money charge(int days) {
        return per == FeeBasis.DAY ? amount.times(days) : amount;
    }

    public FeeCode code() {
        return code;
    }

    public Money amount() {
        return amount;
    }

    public FeeBasis per() {
        return per;
    }
}
