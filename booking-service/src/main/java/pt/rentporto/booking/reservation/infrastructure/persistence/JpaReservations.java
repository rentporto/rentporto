package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Reservations in the {@code reservation} schema. The unique constraints decide between two requests that book the
 * same quote, or repeat the same key, at the same time.
 */
@Repository
class JpaReservations implements Reservations {

    static final String QUOTE_ID = "reservations_quote_id_key";
    static final String IDEMPOTENCY_KEY = "reservations_idempotency_key_key";

    private final EntityManager entityManager;

    JpaReservations(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Reservation> withId(UUID id) {
        return Optional.ofNullable(entityManager.find(Reservation.class, id));
    }

    @Override
    public Optional<Reservation> lock(UUID id) {
        return Optional.ofNullable(entityManager.find(Reservation.class, id, LockModeType.PESSIMISTIC_WRITE));
    }

    @Override
    public Optional<Reservation> withIdempotencyKey(UUID customerId, String idempotencyKey) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r WHERE r.customerId = :customer AND r.idempotencyKey = :key
                        """, Reservation.class)
                .setParameter("customer", customerId)
                .setParameter("key", idempotencyKey)
                .getResultStream()
                .findFirst();
    }

    @Override
    public boolean quoteBooked(UUID quoteId) {
        return !entityManager.createQuery("SELECT r.id FROM Reservation r WHERE r.quoteId = :quote", UUID.class)
                .setParameter("quote", quoteId)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }

    @Override
    public List<Reservation> returnedWithOpenOccupation(StationCategory stationCategory) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r
                        WHERE r.pickupStation = :station AND r.categoryCode = :category
                          AND r.returnStation <> r.pickupStation
                          AND r.returnedAt IS NOT NULL AND r.capacityReleasedAt IS NULL
                        ORDER BY r.returnedAt
                        """, Reservation.class)
                .setParameter("station", stationCategory.stationCode())
                .setParameter("category", stationCategory.categoryCode())
                .getResultList();
    }

    @Override
    public List<UUID> overdue(Instant now, int limit) {
        return entityManager.createQuery("""
                        SELECT r.id FROM Reservation r
                        WHERE r.status = :pending AND r.paymentDeadline <= :now
                        ORDER BY r.paymentDeadline
                        """, UUID.class)
                .setParameter("pending", ReservationStatus.PENDING_PAYMENT)
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    public List<UUID> notPickedUp(Instant pickupBefore, int limit) {
        return entityManager.createQuery("""
                        SELECT r.id FROM Reservation r
                        WHERE r.status = :confirmed AND r.pickupAt <= :pickupBefore
                        ORDER BY r.pickupAt
                        """, UUID.class)
                .setParameter("confirmed", ReservationStatus.CONFIRMED)
                .setParameter("pickupBefore", pickupBefore)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    public List<Reservation> ofCustomer(UUID customerId) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r
                        WHERE r.customerId = :customer
                        ORDER BY r.createdAt DESC
                        """, Reservation.class)
                .setParameter("customer", customerId)
                .getResultList();
    }

    @Override
    public List<Reservation> toPickUp(String station, Instant from, Instant to) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r
                        WHERE r.status = :confirmed AND r.pickupStation = :station
                          AND r.pickupAt >= :from AND r.pickupAt < :to
                        ORDER BY r.pickupAt
                        """, Reservation.class)
                .setParameter("confirmed", ReservationStatus.CONFIRMED)
                .setParameter("station", station)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
    }

    @Override
    public long countIn(ReservationStatus status) {
        return entityManager.createQuery("SELECT count(r) FROM Reservation r WHERE r.status = :status", Long.class)
                .setParameter("status", status)
                .getSingleResult();
    }

    @Override
    public void add(Reservation reservation) {
        try {
            entityManager.persist(reservation);
            entityManager.flush();
        } catch (PersistenceException e) {
            String constraint = constraintName(e);
            if (QUOTE_ID.equals(constraint)) {
                throw new QuoteAlreadyUsedException(reservation.quoteId());
            }
            if (IDEMPOTENCY_KEY.equals(constraint)) {
                throw new IdempotencyKeyTakenException("of the customer " + reservation.customerId());
            }
            throw e;
        }
    }

    private static String constraintName(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
        }
        return null;
    }
}
