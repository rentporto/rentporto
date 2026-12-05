package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;

/**
 * Vehicles reserved by station, category and day, in the {@code reservation} schema.
 */
@Repository
class JpaCapacityUsages implements CapacityUsages {

    private final EntityManager entityManager;

    JpaCapacityUsages(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Map<String, Map<LocalDate, Integer>> atStation(String stationCode, LocalDate first, LocalDate last) {
        return entityManager.createQuery("""
                        SELECT u FROM CapacityUsage u
                        WHERE u.id.stationCategory.stationCode = :station AND u.id.day BETWEEN :first AND :last
                        """, CapacityUsage.class)
                .setParameter("station", stationCode)
                .setParameter("first", first)
                .setParameter("last", last)
                .getResultStream()
                .collect(Collectors.groupingBy(usage -> usage.stationCategory().categoryCode(),
                        Collectors.toMap(CapacityUsage::day, CapacityUsage::reserved)));
    }

    @Override
    public List<CapacityUsage> lock(StationCategory stationCategory, LocalDate first, LocalDate last) {
        entityManager.createNativeQuery("""
                        INSERT INTO reservation.capacity_usage (station_code, category_code, day, reserved)
                        SELECT :station, :category, CAST(day AS DATE), 0
                        FROM generate_series(CAST(:first AS DATE), CAST(:last AS DATE), INTERVAL '1 day') AS day
                        ORDER BY day
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter("station", stationCategory.stationCode())
                .setParameter("category", stationCategory.categoryCode())
                .setParameter("first", first)
                .setParameter("last", last)
                .executeUpdate();
        return entityManager.createQuery("""
                        SELECT u FROM CapacityUsage u
                        WHERE u.id.stationCategory = :stationCategory AND u.id.day BETWEEN :first AND :last
                        ORDER BY u.id.day
                        """, CapacityUsage.class)
                .setParameter("stationCategory", stationCategory)
                .setParameter("first", first)
                .setParameter("last", last)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public void save(CapacityUsage usage) {
        entityManager.merge(usage);
        entityManager.flush();
    }
}
