package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.model.Availability;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;
import pt.rentporto.booking.reservation.domain.service.Occupancy;

/**
 * Availability of the categories at a station.
 */
@Service
@Transactional(readOnly = true)
public class AvailabilityQueries {

    private final CategoryViews categories;
    private final CapacityViews capacity;
    private final Clock clock;

    AvailabilityQueries(CategoryViews categories, CapacityViews capacity, Clock clock) {
        this.categories = categories;
        this.capacity = capacity;
        this.clock = clock;
    }

    /**
     * The availability of each category for a period, on the days a reservation for it would occupy the pick-up
     * station. A category without capacity on one of those days is unavailable.
     *
     * @param pickupStation code of the pick-up station
     * @param returnStation code of the return station
     * @param period        pick-up and return
     * @return every category the Fleet published, with its availability
     */
    public List<Availability> availability(String pickupStation, String returnStation, RentalPeriod period) {
        LocalDate today = clock.instant().atZone(RentalPeriod.STATIONS_ZONE).toLocalDate();
        List<LocalDate> days = Occupancy.daysOccupied(period, !pickupStation.equals(returnStation), today);
        return categories.all().stream()
                .map(category -> availability(pickupStation, category, days))
                .toList();
    }

    private Availability availability(String stationCode, CategoryView category, List<LocalDate> days) {
        Map<LocalDate, CapacityView> kept = capacity
                .between(stationCode, category.categoryCode(), days.getFirst(), days.getLast()).stream()
                .collect(Collectors.toMap(day -> day.id().day(), Function.identity()));
        int published = capacity.last(stationCode, category.categoryCode()).map(CapacityView::capacity).orElse(0);
        return new Availability(category.categoryCode(), category.name(),
                Occupancy.available(days, kept, published));
    }
}
