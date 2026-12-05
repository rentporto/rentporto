package pt.rentporto.booking.reservation.domain.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.StationCategory;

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
     * Locks the vehicles reserved at a station on every day of a range, in ascending order of day, until the end of
     * the transaction ({@code SELECT … FOR UPDATE}); a day without a row gets one, with none reserved. Two
     * transactions that lock the same days lock them in the same order, so they never deadlock.
     *
     * @param stationCategory station and category
     * @param first           first day
     * @param last            last day, included
     * @return the usage of each day, in ascending order
     */
    List<CapacityUsage> lock(StationCategory stationCategory, LocalDate first, LocalDate last);

    /**
     * Stores the vehicles reserved on a day.
     *
     * @param usage the usage
     */
    void save(CapacityUsage usage);
}
