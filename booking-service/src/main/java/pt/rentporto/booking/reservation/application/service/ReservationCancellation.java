package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotFoundException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Cancels a confirmed reservation, the saga of the cancellation (ADR-06, ADR-38). In one transaction, with the
 * reservation locked like the outcome of its payment and its expiry: it becomes {@code CANCELLED} with the fee the
 * policy keeps, its capacity is released, the payment module is asked to refund the rest, and
 * {@code ReservationCancelled} goes to the outbox.
 */
@Service
public class ReservationCancellation {

    /** Reason of the refund of a cancelled reservation. */
    static final String RESERVATION_CANCELLED = "RESERVATION_CANCELLED";

    private final Reservations reservations;
    private final PricingApi pricing;
    private final ReservedCapacity capacity;
    private final ReservationEvents events;
    private final ApplicationEventPublisher payments;
    private final Clock clock;

    ReservationCancellation(Reservations reservations, PricingApi pricing, ReservedCapacity capacity,
            ReservationEvents events, ApplicationEventPublisher payments, Clock clock) {
        this.reservations = reservations;
        this.pricing = pricing;
        this.capacity = capacity;
        this.events = events;
        this.payments = payments;
        this.clock = clock;
    }

    /**
     * Cancels a reservation.
     *
     * @param id         reservation identifier
     * @param customerId customer who asks, or {@code null} for an agent
     * @param reason     why it is cancelled, or {@code null}
     * @return the reservation, {@code CANCELLED}
     * @throws ReservationNotFoundException if there is no such reservation
     * @throws pt.rentporto.booking.reservation.domain.exception.ReservationNotOwnedException if it is of another
     *         customer
     * @throws pt.rentporto.booking.reservation.domain.exception.ReservationNotCancellableException if it is not
     *         confirmed, or its pick-up time has come
     */
    @Transactional
    public Reservation cancel(UUID id, UUID customerId, String reason) {
        Reservation reservation = reservations.lock(id).orElseThrow(() -> new ReservationNotFoundException(id));
        ReservationQueries.requireOwner(reservation, customerId);
        reservation.cancel(clock.instant(), pricing.oneDayCents(reservation.quoteId()), reason);
        if (reservation.holdsCapacity()) {
            capacity.release(reservation);
        }
        if (reservation.refundCents() > 0) {
            payments.publishEvent(new RefundPayment(
                    reservation.paymentId(), id, reservation.refundCents(), RESERVATION_CANCELLED));
        }
        events.cancelled(reservation);
        return reservation;
    }
}
