package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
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
    public void save(CapacityUsage usage) {
        entityManager.merge(usage);
        entityManager.flush();
    }
}
