package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import pt.rentporto.booking.pricing.domain.exception.InvalidRateException;

/**
 * Base daily rate of a vehicle category, before seasons and discounts. Quotes read it when they are issued, so a
 * change applies to the next quote and never to one already issued.
 */
@Entity
@Table(name = "rate_cards", schema = "pricing")
public class RateCard {

    @Id
    @Column(name = "category_code")
    private String categoryCode;

    @Column(name = "daily_rate_cents", nullable = false)
    private long dailyRateCents;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RateCard() {
    }

    /**
     * Creates the rate card of a category.
     *
     * @param category  category published by the Fleet
     * @param dailyRate price per 24-hour day; more than zero
     * @param now       current instant
     * @return the rate card
     * @throws InvalidRateException if the rate is zero
     */
    public static RateCard create(PublishedCategory category, Money dailyRate, Instant now) {
        RateCard rateCard = new RateCard();
        rateCard.categoryCode = Objects.requireNonNull(category, "category").code();
        rateCard.change(dailyRate, now);
        return rateCard;
    }

    /**
     * Sets a new daily rate.
     *
     * @param dailyRate price per 24-hour day; more than zero
     * @param now       current instant
     * @throws InvalidRateException if the rate is zero
     */
    public void change(Money dailyRate, Instant now) {
        Objects.requireNonNull(dailyRate, "dailyRate");
        if (dailyRate.isZero()) {
            throw new InvalidRateException();
        }
        this.dailyRateCents = dailyRate.cents();
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    public String categoryCode() {
        return categoryCode;
    }

    public Money dailyRate() {
        return Money.ofCents(dailyRateCents);
    }
}
