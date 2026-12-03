package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.exception.InvalidPeriodException;
import pt.rentporto.booking.reservation.domain.model.BookingPeriod;
import pt.rentporto.booking.reservation.domain.model.CategoryAvailability;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;
import pt.rentporto.booking.reservation.domain.service.AvailabilityRules;

/**
 * Availability of the categories for a rental, read from the read models of the Fleet and the vehicles already
 * reserved, without calling the fleet-service.
 */
@Service
public class AvailabilityQueries {

    private final CategoryViews categories;
    private final CapacityViews capacities;
    private final CapacityUsages usages;
    private final Clock clock;

    AvailabilityQueries(CategoryViews categories, CapacityViews capacities, CapacityUsages usages, Clock clock) {
        this.categories = categories;
        this.capacities = capacities;
        this.usages = usages;
        this.clock = clock;
    }

    /**
     * Availability of every category the Fleet published, at the pick-up station, for every day of the period. The
     * categories that cannot be booked are listed too, with nothing available. The return station does not change
     * the availability yet: the one-way rule comes in RP-29.
     *
     * @param pickupStation code of the pick-up station
     * @param returnStation code of the return station
     * @param pickupAt      pick-up instant
     * @param returnAt      return instant
     * @return the availability of each category, by code
     * @throws InvalidPeriodException if the return is not after the pick-up
     */
    @Transactional(readOnly = true)
    public List<CategoryAvailability> availability(
            String pickupStation, String returnStation, Instant pickupAt, Instant returnAt) {
        List<LocalDate> days = new BookingPeriod(pickupAt, returnAt).days(clock.getZone());
        Map<String, Integer> capacityOf = capacities.atStation(pickupStation);
        Map<String, Map<LocalDate, Integer>> reserved =
                usages.atStation(pickupStation, days.getFirst(), days.getLast());
        return categories.all().stream()
                .map(category -> AvailabilityRules.of(
                        category,
                        capacityOf.getOrDefault(category.code(), 0),
                        days,
                        reserved.getOrDefault(category.code(), Map.of())))
                .toList();
    }
}
