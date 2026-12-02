package pt.rentporto.booking.reservation.domain.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.reservation.domain.model.CapacityView;

/**
 * Capacity of each category at each station, day by day.
 */
public interface CapacityViews {

    /**
     * The days of a category at a station between two dates.
     *
     * @param stationCode  station
     * @param categoryCode category
     * @param from         first day, included
     * @param to           last day, included
     * @return the days kept, in ascending order
     */
    List<CapacityView> between(String stationCode, String categoryCode, LocalDate from, LocalDate to);

    /**
     * Locks the days of a category at a station between two dates until the end of the transaction, always in
     * ascending order of day, so two transactions never wait for each other in a cycle ({@code SELECT … FOR UPDATE}).
     *
     * @param stationCode  station
     * @param categoryCode category
     * @param from         first day, included
     * @param to           last day, included
     * @return the days kept, locked and in ascending order
     */
    List<CapacityView> lock(String stationCode, String categoryCode, LocalDate from, LocalDate to);

    /**
     * Locks every day kept of a category at a station from a date on, in ascending order of day.
     *
     * @param stationCode  station
     * @param categoryCode category
     * @param from         first day, included
     * @return the days kept, locked and in ascending order
     */
    List<CapacityView> lockFrom(String stationCode, String categoryCode, LocalDate from);

    /**
     * Keeps the days between two dates that are not kept yet, with a capacity and no reservations. Another
     * transaction that keeps the same day at the same time does not make this one fail.
     *
     * @param stationCode       station
     * @param categoryCode      category
     * @param from              first day, included
     * @param to                last day, included
     * @param capacity          capacity of the new days
     * @param capacityChangedAt when the Fleet published it
     */
    void keep(String stationCode, String categoryCode, LocalDate from, LocalDate to, int capacity,
            Instant capacityChangedAt);

    /**
     * The last day kept of a category at a station, which has the capacity the Fleet published last.
     *
     * @param stationCode  station
     * @param categoryCode category
     * @return the day, if the Fleet has published a capacity
     */
    Optional<CapacityView> last(String stationCode, String categoryCode);
}
