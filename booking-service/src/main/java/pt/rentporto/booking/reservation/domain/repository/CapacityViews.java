package pt.rentporto.booking.reservation.domain.repository;

import java.util.Map;
import java.util.Optional;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.StationCategory;

/**
 * Capacities published by the Fleet. Implemented in the infrastructure.
 */
public interface CapacityViews {

    /**
     * Finds the capacity of a category at a station.
     *
     * @param id station and category
     * @return the capacity, if the Fleet published one
     */
    Optional<CapacityView> of(StationCategory id);

    /**
     * Locks the capacity of a category at a station until the end of the transaction. Every change to the vehicles
     * taken up at a station and category locks it first, so those changes never interleave (ADR-35).
     *
     * @param id station and category
     * @return the capacity, if the Fleet published one
     */
    Optional<CapacityView> lock(StationCategory id);

    /**
     * Capacities of every category at a station.
     *
     * @param stationCode station code
     * @return the capacity of each category, by category code
     */
    Map<String, Integer> atStation(String stationCode);

    /**
     * Stores a capacity published for the first time.
     *
     * @param capacity the capacity
     */
    void add(CapacityView capacity);
}
