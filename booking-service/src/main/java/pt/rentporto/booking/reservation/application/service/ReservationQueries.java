package pt.rentporto.booking.reservation.application.service;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotFoundException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Reads of the reservations.
 */
@Service
@Transactional(readOnly = true)
public class ReservationQueries {

    private final Reservations reservations;

    ReservationQueries(Reservations reservations) {
        this.reservations = reservations;
    }

    /**
     * Reads a reservation.
     *
     * @param reservationId reservation
     * @return the reservation
     * @throws ReservationNotFoundException if there is no such reservation
     */
    public Reservation reservation(UUID reservationId) {
        return reservations.withId(reservationId).orElseThrow(() -> new ReservationNotFoundException(reservationId));
    }

    /**
     * Reads a reservation of a customer; those of other customers are not found.
     *
     * @param reservationId reservation
     * @param customerId    customer
     * @return the reservation
     * @throws ReservationNotFoundException if the customer has no such reservation
     */
    public Reservation reservationOf(UUID reservationId, UUID customerId) {
        return reservations.withId(reservationId)
                .filter(reservation -> reservation.customerId().equals(customerId))
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
    }
}
