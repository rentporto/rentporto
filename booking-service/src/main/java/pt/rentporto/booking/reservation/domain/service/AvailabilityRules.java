package pt.rentporto.booking.reservation.domain.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import pt.rentporto.booking.reservation.domain.model.CategoryAvailability;
import pt.rentporto.booking.reservation.domain.model.CategoryView;

/**
 * Availability of a category at a station for a period: on each day, the capacity of the station less the vehicles
 * already reserved that day; for the period, the lowest of those days, never below zero. A category without capacity
 * at the station, or with no vehicle free on one of the days, is unavailable.
 */
public final class AvailabilityRules {

    private AvailabilityRules() {
    }

    /**
     * Availability of a category for a period.
     *
     * @param category   the category
     * @param capacity   vehicles of the category the station can deliver
     * @param days       days of the period
     * @param reservedOn vehicles of the category already reserved at the station, by day; a day without a value has
     *                   none
     * @return the availability
     */
    public static CategoryAvailability of(
            CategoryView category, int capacity, List<LocalDate> days, Map<LocalDate, Integer> reservedOn) {
        int lowest = days.stream()
                .mapToInt(day -> capacity - reservedOn.getOrDefault(day, 0))
                .min()
                .orElse(capacity);
        return new CategoryAvailability(category, Math.max(0, lowest));
    }
}
