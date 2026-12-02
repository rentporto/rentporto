package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.repository.RateCards;

/**
 * Rate cards in the {@code pricing} schema. Every read goes to the database, so a quote always gets the current rate.
 */
@Repository
class JpaRateCards implements RateCards {

    private final EntityManager entityManager;

    JpaRateCards(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<RateCard> of(String categoryCode) {
        return Optional.ofNullable(entityManager.find(RateCard.class, categoryCode));
    }

    @Override
    public void save(RateCard rateCard) {
        if (!entityManager.contains(rateCard)) {
            entityManager.persist(rateCard);
        }
        entityManager.flush();
    }
}
