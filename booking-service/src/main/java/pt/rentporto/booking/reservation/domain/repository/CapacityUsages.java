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
     * @return the vehicles reserved, by category code and day, the open one-way occupations included; a missing day
     *         has none
     */
    Map<String, Map<LocalDate, Integer>> atStation(String stationCode, LocalDate first, LocalDate last);

    /**
     * Locks the vehicles reserved at a station on every day of a range, in ascending order of day, until the end of
     * the transaction ({@code SELECT … FOR UPDATE}); a day without a row gets one, counting the open one-way
     * occupations that already cover it. Two transactions that lock the same days lock them in the same order, so they
     * never deadlock.
     *
     * @param stationCategory station and category
     * @param first           first day
     * @param last            last day, included
     * @return the usage of each day, in ascending order
     */
    List<CapacityUsage> lock(StationCategory stationCategory, LocalDate first, LocalDate last);

    /**
     * Like {@link #lock}, but returns every day from the first on, also those after the last that already have a
     * row: a one-way occupation has no end (ADR-35).
     *
     * @param stationCategory station and category
     * @param first           first day
     * @param last            last day that must have a row
     * @return the usage of each day from the first, in ascending order
     */
    List<CapacityUsage> lockFrom(StationCategory stationCategory, LocalDate first, LocalDate last);

    /**
     * Stores the vehicles reserved on a day.
     *
     * @param usage the usage
     */
    void save(CapacityUsage usage);
}
