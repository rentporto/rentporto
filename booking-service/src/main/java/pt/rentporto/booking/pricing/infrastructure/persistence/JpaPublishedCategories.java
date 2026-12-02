package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.repository.PublishedCategories;

@Repository
class JpaPublishedCategories implements PublishedCategories {

    private final EntityManager entityManager;

    JpaPublishedCategories(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<PublishedCategory> withCode(String code) {
        return Optional.ofNullable(entityManager.find(PublishedCategory.class, code));
    }

    @Override
    public void add(PublishedCategory category) {
        entityManager.persist(category);
    }
}
