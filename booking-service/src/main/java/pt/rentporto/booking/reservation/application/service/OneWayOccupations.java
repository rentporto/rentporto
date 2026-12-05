package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Ends the open occupations of the one-way reservations (ADR-35). The capacity the Fleet publishes for a station counts
 * the vehicles whose station it is, also while they are out; a one-way vehicle stops being counted only when the Fleet
 * handles its return and publishes the new capacity. So the occupation stops counting when both have arrived, in either
 * order: the return of the vehicle and a capacity of the pick-up station published after it. In between, the station
 * shows one vehicle too few, never one too many.
 */
@Service
public class OneWayOccupations {

    private final Reservations reservations;
    private final CapacityViews capacities;
    private final CapacityUsages usages;
    private final Clock clock;

    OneWayOccupations(Reservations reservations, CapacityViews capacities, CapacityUsages usages, Clock clock) {
        this.reservations = reservations;
        this.capacities = capacities;
        this.usages = usages;
        this.clock = clock;
    }

    /**
     * Records the return of the vehicle of a reservation. A reservation that is not one-way, or that does not exist
     * here, is left as it is.
     *
     * @param reservationId reservation fulfilled by the rental
     * @param returnedAt    when the vehicle was returned
     */
    @Transactional
    public void vehicleReturned(UUID reservationId, Instant returnedAt) {
        reservations.withId(reservationId).filter(Reservation::oneWay).ifPresent(reservation -> {
            Optional<CapacityView> capacity = capacities.lock(
                    new StationCategory(reservation.pickupStation(), reservation.categoryCode()));
            if (reservation.vehicleReturned(returnedAt)
                    && capacity.filter(view -> reservation.releasableAfter(view.changedAt())).isPresent()) {
                release(reservation);
            }
        });
    }

    /**
     * Releases the open occupations whose vehicle was returned before the capacity just published. Called in the
     * transaction that records the capacity, with its row locked.
     *
     * @param stationCategory station and category of the capacity
     * @param changedAt       when the Fleet last changed it
     */
    void capacityPublished(StationCategory stationCategory, Instant changedAt) {
        reservations.returnedWithOpenOccupation(stationCategory).stream()
                .filter(reservation -> reservation.releasableAfter(changedAt))
                .forEach(this::release);
    }

    private void release(Reservation reservation) {
        StationCategory stationCategory = new StationCategory(reservation.pickupStation(), reservation.categoryCode());
        for (CapacityUsage day : usages.lockFrom(stationCategory, reservation.firstDay(), reservation.firstDay())) {
            day.release();
        }
        reservation.releaseOccupation(clock.instant());
    }
}
