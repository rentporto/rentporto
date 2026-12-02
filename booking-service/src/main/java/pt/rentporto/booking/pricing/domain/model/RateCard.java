package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Base daily rate of a vehicle category, before seasons and discounts.
 */
@Entity
@Table(schema = "pricing", name = "rate_cards")
public class RateCard {

    @Id
    @Column(name = "category_code")
    private String categoryCode;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "daily_rate_cents", nullable = false))
    private Money dailyRate;

    protected RateCard() {
    }

    public RateCard(String categoryCode, Money dailyRate) {
        this.categoryCode = Objects.requireNonNull(categoryCode, "categoryCode");
        this.dailyRate = Objects.requireNonNull(dailyRate, "dailyRate");
    }

    /**
     * Sets a new daily rate; quotes already issued keep theirs.
     *
     * @param dailyRate new rate
     */
    public void change(Money dailyRate) {
        this.dailyRate = Objects.requireNonNull(dailyRate, "dailyRate");
    }

    public String categoryCode() {
        return categoryCode;
    }

    public Money dailyRate() {
        return dailyRate;
    }
}
