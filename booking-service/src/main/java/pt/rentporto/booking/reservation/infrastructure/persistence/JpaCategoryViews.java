package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;

/**
 * Categories in the {@code reservation} schema.
 */
@Repository
class JpaCategoryViews implements CategoryViews {

    private final EntityManager entityManager;

    JpaCategoryViews(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<CategoryView> withCode(String categoryCode) {
        return Optional.ofNullable(entityManager.find(CategoryView.class, categoryCode));
    }

    @Override
    public List<CategoryView> all() {
        return entityManager.createQuery("SELECT c FROM CategoryView c ORDER BY c.categoryCode", CategoryView.class)
                .getResultList();
    }

    @Override
    public void add(CategoryView category) {
        entityManager.persist(category);
    }
}
