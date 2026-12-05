package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;

/**
 * Vehicles reserved by station, category and day, in the {@code reservation} schema. A day with no row yet is taken
 * up only by the open one-way occupations that cover it, which are read from the reservations (ADR-35).
 */
@Repository
class JpaCapacityUsages implements CapacityUsages {

    private final EntityManager entityManager;

    JpaCapacityUsages(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Map<String, Map<LocalDate, Integer>> atStation(String stationCode, LocalDate first, LocalDate last) {
        Map<String, Map<LocalDate, Integer>> reserved = new HashMap<>();
        entityManager.createQuery("""
                        SELECT u FROM CapacityUsage u
                        WHERE u.id.stationCategory.stationCode = :station AND u.id.day BETWEEN :first AND :last
                        """, CapacityUsage.class)
                .setParameter("station", stationCode)
                .setParameter("first", first)
                .setParameter("last", last)
                .getResultStream()
                .forEach(usage -> reserved
                        .computeIfAbsent(usage.stationCategory().categoryCode(), code -> new HashMap<>())
                        .put(usage.day(), usage.reserved()));
        openOccupationsFrom(stationCode).forEach((category, firstDays) -> {
            Map<LocalDate, Integer> byDay = reserved.computeIfAbsent(category, code -> new HashMap<>());
            first.datesUntil(last.plusDays(1)).forEach(day -> byDay.computeIfAbsent(day,
                    missing -> (int) firstDays.stream().filter(firstDay -> !firstDay.isAfter(missing)).count()));
        });
        return reserved;
    }

    @Override
    public List<CapacityUsage> lock(StationCategory stationCategory, LocalDate first, LocalDate last) {
        addMissingDays(stationCategory, first, last);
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
    public List<CapacityUsage> lockFrom(StationCategory stationCategory, LocalDate first, LocalDate last) {
        addMissingDays(stationCategory, first, last);
        return entityManager.createQuery("""
                        SELECT u FROM CapacityUsage u
                        WHERE u.id.stationCategory = :stationCategory AND u.id.day >= :first
                        ORDER BY u.id.day
                        """, CapacityUsage.class)
                .setParameter("stationCategory", stationCategory)
                .setParameter("first", first)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public void save(CapacityUsage usage) {
        entityManager.merge(usage);
        entityManager.flush();
    }

    /**
     * Gives each missing day a row that counts the open one-way occupations already covering it.
     */
    private void addMissingDays(StationCategory stationCategory, LocalDate first, LocalDate last) {
        entityManager.flush();
        entityManager.createNativeQuery("""
                        INSERT INTO reservation.capacity_usage (station_code, category_code, day, reserved)
                        SELECT :station, :category, CAST(day AS DATE),
                               (SELECT count(*) FROM reservation.reservations r
                                WHERE r.pickup_station = :station AND r.category_code = :category
                                  AND r.return_station <> r.pickup_station AND r.occupation_released_at IS NULL
                                  AND r.first_day <= CAST(day AS DATE))
                        FROM generate_series(CAST(:first AS DATE), CAST(:last AS DATE), INTERVAL '1 day') AS day
                        ORDER BY day
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter("station", stationCategory.stationCode())
                .setParameter("category", stationCategory.categoryCode())
                .setParameter("first", first)
                .setParameter("last", last)
                .executeUpdate();
    }

    private Map<String, List<LocalDate>> openOccupationsFrom(String stationCode) {
        Map<String, List<LocalDate>> open = new HashMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT category_code, first_day FROM reservation.reservations
                        WHERE pickup_station = :station AND return_station <> pickup_station
                          AND occupation_released_at IS NULL
                        """)
                .setParameter("station", stationCode)
                .getResultList();
        for (Object[] row : rows) {
            LocalDate firstDay = row[1] instanceof Date date ? date.toLocalDate() : (LocalDate) row[1];
            open.computeIfAbsent((String) row[0], code -> new ArrayList<>()).add(firstDay);
        }
        return open;
    }
}
