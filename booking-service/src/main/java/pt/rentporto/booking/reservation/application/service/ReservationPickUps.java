package pt.rentporto.booking.reservation.application.service;

import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Records that the customer picked up the vehicle of a reservation, from {@code RentalStarted} of the
 * rental-service: the reservation becomes {@code FULFILLED}, so it is never a no-show and can no longer be cancelled
 * (ADR-39). It keeps its capacity, which its rental now uses.
 */
@Service
public class ReservationPickUps {

    private static final Logger LOG = LoggerFactory.getLogger(ReservationPickUps.class);

    private final Reservations reservations;

    ReservationPickUps(Reservations reservations) {
        this.reservations = reservations;
    }

    /**
     * Fulfils a reservation whose vehicle was picked up.
     *
     * @param reservationId reservation picked up
     * @param pickedUpAt    when
     */
    @Transactional
    public void pickedUp(UUID reservationId, Instant pickedUpAt) {
        reservations.lock(reservationId).ifPresentOrElse(reservation -> {
            if (!reservation.fulfil(pickedUpAt)) {
                LOG.warn("Reservation {} picked up in {}; nothing changes", reservationId, reservation.status());
            }
        }, () -> LOG.warn("Pick-up of the unknown reservation {}", reservationId));
    }
}
