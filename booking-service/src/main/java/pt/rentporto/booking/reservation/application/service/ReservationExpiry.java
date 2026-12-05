package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Expires the reservations whose prepayment did not complete within 15 minutes, so that nobody keeps a vehicle they
 * will not pick up (ADR-06). Each reservation expires in its own transaction, locked like the outcome of its payment,
 * so a payment and the expiry never both win: the one that arrives second sees the state the first left. Its capacity
 * is released and {@code ReservationExpired} goes to the outbox. There is nothing to cancel with the provider, which
 * always answers within its timeout (ADR-29).
 */
@Service
public class ReservationExpiry {

    /** Most reservations expired in one run; the next run takes the rest. */
    static final int BATCH = 100;

    private final Reservations reservations;
    private final ReservedCapacity capacity;
    private final ReservationEvents events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ReservationExpiry(Reservations reservations, ReservedCapacity capacity, ReservationEvents events,
            TransactionTemplate transaction, Clock clock) {
        this.reservations = reservations;
        this.capacity = capacity;
        this.events = events;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Expires the reservations whose payment deadline has passed.
     *
     * @return how many expired
     */
    public int expireOverdue() {
        Instant now = clock.instant();
        List<UUID> overdue = transaction.execute(status -> reservations.overdue(now, BATCH));
        int expired = 0;
        for (UUID id : overdue) {
            if (Boolean.TRUE.equals(transaction.execute(status -> expire(id, now)))) {
                expired++;
            }
        }
        return expired;
    }

    private boolean expire(UUID id, Instant now) {
        Reservation reservation = reservations.lock(id).orElse(null);
        if (reservation == null || !reservation.expire(now)) {
            return false;
        }
        if (reservation.holdsCapacity()) {
            capacity.release(reservation);
        }
        events.expired(reservation);
        return true;
    }
}
