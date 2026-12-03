package pt.rentporto.booking.reservation.domain.repository;

import java.time.LocalDate;
import java.util.Map;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;

/**
 * Vehicles reserved at each station, category and day. Implemented in the infrastructure.
 */
public interface CapacityUsages {

    /**
     * Vehicles reserved at a station on a range of days.
     *
     * @param stationCode station code
     * @param first       first day
     * @param last        last day, included
     * @return the vehicles reserved, by category code and day; a missing day has none
     */
    Map<String, Map<LocalDate, Integer>> atStation(String stationCode, LocalDate first, LocalDate last);

    /**
     * Stores the vehicles reserved on a day.
     *
     * @param usage the usage
     */
    void save(CapacityUsage usage);
}
