package pt.rentporto.booking.reservation.application.service;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotFoundException;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Open occupations of the one-way rentals (Proposal §9.5): the vehicle does not come back to the pick-up station, so
 * the reservation occupies it up to the end of the horizon. It stops counting when both the return of the vehicle and
 * a capacity of the pick-up station published after the return have arrived, in any order, so the station never shows
 * one vehicle too many (ADR-33).
 */
@Service
@Transactional
public class OpenOccupations {

    private final Reservations reservations;
    private final CapacityViews capacity;

    OpenOccupations(Reservations reservations, CapacityViews capacity) {
        this.reservations = reservations;
        this.capacity = capacity;
    }

    /**
     * Records the return of the vehicle of a reservation.
     *
     * @param reservationId reservation
     * @param returnedAt    when the vehicle was returned
     * @throws ReservationNotFoundException if there is no such reservation
     */
    public void vehicleReturned(UUID reservationId, Instant returnedAt) {
        Reservation reservation = reservations.withId(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        reservation.vehicleReturned(returnedAt);
        capacity.last(reservation.pickupStation(), reservation.categoryCode())
                .ifPresent(published -> close(reservation, published.capacityChangedAt()));
    }

    /**
     * Closes the open occupations of the one-way rentals already returned from a station, after the Fleet published
     * a capacity of it.
     *
     * @param stationCode  station
     * @param categoryCode category
     * @param changedAt    when the Fleet published the capacity
     */
    public void capacityPublished(String stationCode, String categoryCode, Instant changedAt) {
        for (Reservation reservation : reservations.returnedWithOpenOccupation(stationCode, categoryCode)) {
            close(reservation, changedAt);
        }
    }

    private void close(Reservation reservation, Instant capacityChangedAt) {
        if (reservation.closeOpenOccupation(capacityChangedAt)) {
            capacity.lock(reservation.pickupStation(), reservation.categoryCode(), reservation.firstDayOccupied(),
                    reservation.lastDayOccupied()).forEach(CapacityView::release);
        }
    }
}
