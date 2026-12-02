package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;
import pt.rentporto.booking.reservation.domain.service.Occupancy;

/**
 * Translates what the Fleet publishes into the read models of Reservations (Anti-Corruption Layer): the categories,
 * with what a driver needs to book them, and the capacity of each station, kept day by day up to the end of the
 * booking horizon.
 */
@Service
@Transactional
public class FleetTranslation {

    private final CategoryViews categories;
    private final CapacityViews capacity;
    private final OpenOccupations openOccupations;
    private final Clock clock;

    FleetTranslation(CategoryViews categories, CapacityViews capacity, OpenOccupations openOccupations,
            Clock clock) {
        this.categories = categories;
        this.capacity = capacity;
        this.openOccupations = openOccupations;
        this.clock = clock;
    }

    /**
     * Takes a category the Fleet created or changed.
     *
     * @param categoryCode        ACRISS code
     * @param name                name
     * @param minimumAge          minimum age of the driver
     * @param minimumLicenseYears minimum years of licence of the driver
     */
    public void categoryChanged(String categoryCode, String name, int minimumAge, int minimumLicenseYears) {
        categories.withCode(categoryCode).ifPresentOrElse(
                category -> category.change(name, minimumAge, minimumLicenseYears),
                () -> categories.add(new CategoryView(categoryCode, name, minimumAge, minimumLicenseYears)));
    }

    /**
     * Takes the capacity the Fleet published for a category at a station, from today on, and closes the open
     * occupations of the one-way rentals returned before it. A capacity older than the one already taken does not
     * change anything.
     *
     * @param stationCode  station
     * @param categoryCode category
     * @param newCapacity  vehicles the station can deliver
     * @param changedAt    when the Fleet published it
     */
    public void capacityChanged(String stationCode, String categoryCode, int newCapacity, Instant changedAt) {
        LocalDate today = clock.instant().atZone(RentalPeriod.STATIONS_ZONE).toLocalDate();
        capacity.keep(stationCode, categoryCode, today, today.plusDays(Occupancy.BOOKING_HORIZON_DAYS), newCapacity,
                changedAt);
        for (CapacityView day : capacity.lockFrom(stationCode, categoryCode, today)) {
            day.changeCapacity(newCapacity, changedAt);
        }
        openOccupations.capacityPublished(stationCode, categoryCode, changedAt);
    }
}
