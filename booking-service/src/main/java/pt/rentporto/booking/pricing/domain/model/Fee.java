package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Fee added to a quote when it applies, e.g. at the airport or on a one-way rental.
 */
@Entity
@Table(name = "fees", schema = "pricing")
public class Fee implements PriceListEntry {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "code")
    private FeeCode code;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(name = "basis", nullable = false)
    private FeeBasis basis;

    protected Fee() {
    }

    /**
     * Creates a fee.
     *
     * @param code   fee code
     * @param amount amount charged
     * @param basis  whether the amount is charged per day or once per rental
     * @return the fee
     */
    public static Fee of(FeeCode code, Money amount, FeeBasis basis) {
        Fee fee = new Fee();
        fee.code = Objects.requireNonNull(code, "code");
        fee.amountCents = Objects.requireNonNull(amount, "amount").cents();
        fee.basis = Objects.requireNonNull(basis, "basis");
        return fee;
    }

    @Override
    public String key() {
        return code.name();
    }

    public FeeCode code() {
        return code;
    }

    public Money amount() {
        return Money.ofCents(amountCents);
    }

    public FeeBasis basis() {
        return basis;
    }
}
