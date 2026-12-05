package pt.rentporto.booking.reservation.application.service;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Completes the booking saga with the outcome of the prepayment (ADR-06): a reservation charged is confirmed and
 * {@code ReservationConfirmed} goes to the other services with the contract terms of its quote; a reservation not
 * charged is marked {@code PAYMENT_FAILED} and frees its capacity. Each reservation is locked while an outcome is
 * applied, and only a reservation still waiting for its payment changes, so an outcome delivered twice changes it
 * once.
 */
@Service
public class ReservationSaga {

    private static final Logger LOG = LoggerFactory.getLogger(ReservationSaga.class);

    private final Reservations reservations;
    private final PricingApi pricing;
    private final ReservedCapacity capacity;
    private final ReservationEvents events;

    ReservationSaga(
            Reservations reservations, PricingApi pricing, ReservedCapacity capacity, ReservationEvents events) {
        this.reservations = reservations;
        this.pricing = pricing;
        this.capacity = capacity;
        this.events = events;
    }

    /**
     * Confirms a reservation whose prepayment was charged.
     *
     * @param reservationId reservation paid
     */
    @Transactional
    public void paymentCompleted(UUID reservationId) {
        reservations.lock(reservationId).ifPresentOrElse(reservation -> {
            if (reservation.confirm()) {
                events.confirmed(reservation, pricing.contractTerms(reservation.quoteId()));
            } else {
                LOG.info("Payment of the reservation {} completed in {}; nothing changes", reservationId,
                        reservation.status());
            }
        }, () -> LOG.warn("Payment completed for the unknown reservation {}", reservationId));
    }

    /**
     * Marks a reservation whose prepayment failed, and frees its capacity.
     *
     * @param reservationId reservation not paid
     */
    @Transactional
    public void paymentFailed(UUID reservationId) {
        reservations.lock(reservationId).ifPresentOrElse(reservation -> {
            if (reservation.paymentFailed()) {
                release(reservation);
            } else {
                LOG.info("Payment of the reservation {} failed in {}; nothing changes", reservationId,
                        reservation.status());
            }
        }, () -> LOG.warn("Payment failed for the unknown reservation {}", reservationId));
    }

    private void release(Reservation reservation) {
        if (reservation.holdsCapacity()) {
            capacity.release(reservation);
        }
    }
}
