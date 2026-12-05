package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;

/**
 * Frees the vehicle a reservation takes up at its pick-up station, in the transaction of the caller, with the same
 * locks as the booking: first the capacity of the station and category, then its days in ascending order (ADR-34,
 * ADR-35). A round trip frees the days of its period; a one-way reservation frees every day from its pick-up on.
 */
@Service
public class ReservedCapacity {

    private final CapacityViews capacities;
    private final CapacityUsages usages;
    private final Clock clock;

    ReservedCapacity(CapacityViews capacities, CapacityUsages usages, Clock clock) {
        this.capacities = capacities;
        this.usages = usages;
        this.clock = clock;
    }

    /**
     * Frees the capacity of a reservation, once.
     *
     * @param reservation the reservation; it must still hold capacity
     */
    void release(Reservation reservation) {
        StationCategory stationCategory = new StationCategory(reservation.pickupStation(), reservation.categoryCode());
        capacities.lock(stationCategory);
        List<CapacityUsage> days = reservation.oneWay()
                ? usages.lockFrom(stationCategory, reservation.firstDay(), reservation.firstDay())
                : usages.lock(stationCategory, reservation.firstDay(), reservation.lastDay());
        for (CapacityUsage day : days) {
            day.release();
        }
        reservation.releaseCapacity(clock.instant());
    }
}
