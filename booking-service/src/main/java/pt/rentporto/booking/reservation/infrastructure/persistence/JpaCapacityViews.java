package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;

/**
 * Capacity in the {@code reservation} schema. New days are inserted with {@code ON CONFLICT DO NOTHING}, so two
 * transactions, also on two replicas, can keep the same day at the same time.
 */
@Repository
class JpaCapacityViews implements CapacityViews {

    private static final String DAYS = """
            SELECT c FROM CapacityView c
            WHERE c.id.stationCode = :station AND c.id.categoryCode = :category AND c.id.day >= :from
            """;

    private final EntityManager entityManager;

    JpaCapacityViews(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<CapacityView> between(String stationCode, String categoryCode, LocalDate from, LocalDate to) {
        return days(stationCode, categoryCode, from, to).getResultList();
    }

    @Override
    public List<CapacityView> lock(String stationCode, String categoryCode, LocalDate from, LocalDate to) {
        return days(stationCode, categoryCode, from, to).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @Override
    public List<CapacityView> lockFrom(String stationCode, String categoryCode, LocalDate from) {
        return entityManager.createQuery(DAYS + " ORDER BY c.id.day", CapacityView.class)
                .setParameter("station", stationCode)
                .setParameter("category", categoryCode)
                .setParameter("from", from)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public void keep(String stationCode, String categoryCode, LocalDate from, LocalDate to, int capacity,
            Instant capacityChangedAt) {
        entityManager.createNativeQuery("""
                        INSERT INTO reservation.capacity_views
                            (station_code, category_code, day, capacity, reserved, capacity_changed_at)
                        SELECT :station, :category, CAST(day AS DATE), :capacity, 0, :changedAt
                        FROM generate_series(CAST(:from AS DATE), CAST(:to AS DATE), INTERVAL '1 day') AS day
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter("station", stationCode)
                .setParameter("category", categoryCode)
                .setParameter("capacity", capacity)
                .setParameter("changedAt", capacityChangedAt)
                .setParameter("from", from)
                .setParameter("to", to)
                .executeUpdate();
    }

    @Override
    public Optional<CapacityView> last(String stationCode, String categoryCode) {
        return entityManager.createQuery("""
                        SELECT c FROM CapacityView c
                        WHERE c.id.stationCode = :station AND c.id.categoryCode = :category
                        ORDER BY c.id.day DESC
                        """, CapacityView.class)
                .setParameter("station", stationCode)
                .setParameter("category", categoryCode)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    private TypedQuery<CapacityView> days(String stationCode, String categoryCode, LocalDate from, LocalDate to) {
        return entityManager.createQuery(DAYS + " AND c.id.day <= :to ORDER BY c.id.day", CapacityView.class)
                .setParameter("station", stationCode)
                .setParameter("category", categoryCode)
                .setParameter("from", from)
                .setParameter("to", to);
    }
}
