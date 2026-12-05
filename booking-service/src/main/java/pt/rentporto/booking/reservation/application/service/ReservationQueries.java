package pt.rentporto.booking.reservation.application.service;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotFoundException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Reads the reservations: a customer sees only their own, an agent at the counter any of them.
 */
@Service
public class ReservationQueries {

    private final Reservations reservations;

    ReservationQueries(Reservations reservations) {
        this.reservations = reservations;
    }

    /**
     * Reads a reservation.
     *
     * @param id         reservation identifier
     * @param customerId customer who asks, or {@code null} for an agent
     * @return the reservation
     * @throws ReservationNotFoundException if there is no such reservation, or it is of another customer
     */
    @Transactional(readOnly = true)
    public Reservation reservation(UUID id, UUID customerId) {
        return reservations.withId(id)
                .filter(reservation -> customerId == null || reservation.customerId().equals(customerId))
                .orElseThrow(() -> new ReservationNotFoundException(id));
    }
}
