package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;

/**
 * Capacities of the Fleet in the {@code reservation} schema.
 */
@Repository
class JpaCapacityViews implements CapacityViews {

    private final EntityManager entityManager;

    JpaCapacityViews(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<CapacityView> of(StationCategory id) {
        return Optional.ofNullable(entityManager.find(CapacityView.class, id));
    }

    @Override
    public Optional<CapacityView> lock(StationCategory id) {
        return Optional.ofNullable(entityManager.find(CapacityView.class, id, LockModeType.PESSIMISTIC_WRITE));
    }

    @Override
    public Map<String, Integer> atStation(String stationCode) {
        return entityManager.createQuery(
                        "SELECT c FROM CapacityView c WHERE c.id.stationCode = :station", CapacityView.class)
                .setParameter("station", stationCode)
                .getResultStream()
                .collect(Collectors.toMap(view -> view.id().categoryCode(), CapacityView::capacity));
    }

    @Override
    public void add(CapacityView capacity) {
        entityManager.persist(capacity);
        entityManager.flush();
    }
}
