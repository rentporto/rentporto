package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.repository.RateCards;

@Repository
class JpaRateCards implements RateCards {

    private final EntityManager entityManager;

    JpaRateCards(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<RateCard> forCategory(String categoryCode) {
        return Optional.ofNullable(entityManager.find(RateCard.class, categoryCode));
    }

    @Override
    public void add(RateCard rateCard) {
        entityManager.persist(rateCard);
    }
}
