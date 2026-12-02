package pt.rentporto.booking.reservation.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.reservation.domain.exception.DuplicateReservationException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Reservations in the {@code reservation} schema. A quote is booked once and an idempotency key creates one
 * reservation per customer: unique constraints guard both, also between replicas.
 */
@Repository
class JpaReservations implements Reservations {

    private static final String QUOTE_BOOKED_ONCE = "uq_reservations_quote";

    private final EntityManager entityManager;

    JpaReservations(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Reservation> withId(UUID reservationId) {
        return Optional.ofNullable(entityManager.find(Reservation.class, reservationId));
    }

    @Override
    public Optional<Reservation> withIdempotencyKey(UUID customerId, String idempotencyKey) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r
                        WHERE r.customerId = :customerId AND r.idempotencyKey = :idempotencyKey
                        """, Reservation.class)
                .setParameter("customerId", customerId)
                .setParameter("idempotencyKey", idempotencyKey)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<Reservation> returnedWithOpenOccupation(String pickupStation, String categoryCode) {
        return entityManager.createQuery("""
                        SELECT r FROM Reservation r
                        WHERE r.pickupStation = :station AND r.categoryCode = :category
                          AND r.pickupStation <> r.returnStation AND r.vehicleReturnedAt IS NOT NULL
                          AND r.openOccupationClosed = false
                        """, Reservation.class)
                .setParameter("station", pickupStation)
                .setParameter("category", categoryCode)
                .getResultList();
    }

    @Override
    public boolean quoteBooked(UUID quoteId) {
        return !entityManager.createQuery("SELECT r.id FROM Reservation r WHERE r.quoteId = :quoteId", UUID.class)
                .setParameter("quoteId", quoteId)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }

    @Override
    public void add(Reservation reservation) {
        try {
            entityManager.persist(reservation);
            entityManager.flush();
        } catch (ConstraintViolationException e) {
            if (QUOTE_BOOKED_ONCE.equals(e.getConstraintName())) {
                throw new QuoteAlreadyUsedException(reservation.quoteId());
            }
            throw new DuplicateReservationException(reservation.idempotencyKey(), e);
        }
    }
}
