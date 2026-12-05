package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Marks as no-show the confirmed reservations not picked up 2 hours after their pick-up time (ADR-06, ADR-39). Each
 * one in its own transaction, locked like its pick-up and its cancellation, so whichever arrives second sees the
 * state the first left: it becomes {@code NO_SHOW} keeping the price of one day, its capacity is released, the
 * payment module is asked to refund the rest, and {@code ReservationNoShow} goes to the outbox.
 */
@Service
public class ReservationNoShows {

    /** Most reservations marked in one run; the next run takes the rest. */
    static final int BATCH = 100;

    /** Reason of the refund of a no-show. */
    static final String NO_SHOW = "NO_SHOW";

    private final Reservations reservations;
    private final PricingApi pricing;
    private final ReservedCapacity capacity;
    private final ReservationEvents events;
    private final ApplicationEventPublisher payments;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ReservationNoShows(Reservations reservations, PricingApi pricing, ReservedCapacity capacity,
            ReservationEvents events, ApplicationEventPublisher payments, TransactionTemplate transaction,
            Clock clock) {
        this.reservations = reservations;
        this.pricing = pricing;
        this.capacity = capacity;
        this.events = events;
        this.payments = payments;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Marks the reservations whose customer did not show up.
     *
     * @return how many were marked
     */
    public int markNoShows() {
        Instant now = clock.instant();
        List<UUID> notPickedUp =
                transaction.execute(status -> reservations.notPickedUp(now.minus(Reservation.NO_SHOW_AFTER), BATCH));
        int marked = 0;
        for (UUID id : notPickedUp) {
            if (Boolean.TRUE.equals(transaction.execute(status -> markNoShow(id, now)))) {
                marked++;
            }
        }
        return marked;
    }

    private boolean markNoShow(UUID id, Instant now) {
        Reservation reservation = reservations.lock(id).orElse(null);
        if (reservation == null || !reservation.noShowAt(now)) {
            return false;
        }
        reservation.markNoShow(now, pricing.oneDayCents(reservation.quoteId()));
        if (reservation.holdsCapacity()) {
            capacity.release(reservation);
        }
        if (reservation.refundCents() > 0) {
            payments.publishEvent(new RefundPayment(reservation.paymentId(), id, reservation.refundCents(), NO_SHOW));
        }
        events.noShow(reservation);
        return true;
    }
}
