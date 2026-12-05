package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotFoundException;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotOwnedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Reads the reservations: a customer sees only their own, an agent at the counter any of them, and the pick-ups
 * expected at a station on a day (ADR-40).
 */
@Service
public class ReservationQueries {

    private final Reservations reservations;
    private final Clock clock;

    ReservationQueries(Reservations reservations, Clock clock) {
        this.reservations = reservations;
        this.clock = clock;
    }

    /**
     * Reads a reservation.
     *
     * @param id         reservation identifier
     * @param customerId customer who asks, or {@code null} for an agent
     * @return the reservation
     * @throws ReservationNotFoundException if there is no such reservation
     * @throws ReservationNotOwnedException if it is of another customer
     */
    @Transactional(readOnly = true)
    public Reservation reservation(UUID id, UUID customerId) {
        Reservation reservation = reservations.withId(id).orElseThrow(() -> new ReservationNotFoundException(id));
        requireOwner(reservation, customerId);
        return reservation;
    }

    /**
     * Reservations of a customer, the most recent first.
     *
     * @param customerId customer
     * @return their reservations, in any state
     */
    @Transactional(readOnly = true)
    public List<Reservation> ofCustomer(UUID customerId) {
        return reservations.ofCustomer(customerId);
    }

    /**
     * Pick-ups expected at a station on a day in Lisbon: the confirmed reservations whose pick-up time falls on it,
     * the earliest first.
     *
     * @param station code of the pick-up station
     * @param date    day of the pick-ups
     * @return the reservations to pick up
     */
    @Transactional(readOnly = true)
    public List<Reservation> pickUps(String station, LocalDate date) {
        return reservations.toPickUp(station, date.atStartOfDay(clock.getZone()).toInstant(),
                date.plusDays(1).atStartOfDay(clock.getZone()).toInstant());
    }

    /**
     * Checks that a customer may see or change a reservation.
     *
     * @param reservation the reservation
     * @param customerId  customer who asks, or {@code null} for an agent
     * @throws ReservationNotOwnedException if it is of another customer
     */
    static void requireOwner(Reservation reservation, UUID customerId) {
        if (customerId != null && !reservation.customerId().equals(customerId)) {
            throw new ReservationNotOwnedException(reservation.id());
        }
    }
}
