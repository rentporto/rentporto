package pt.rentporto.booking.reservation.application.service;

import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;

/**
 * Keeps the read models of the Fleet: the categories with their driver requirements, and the capacity of each
 * category at each station. Only the Fleet changes them, through its events; a change older than the one already
 * recorded is ignored.
 */
@Service
public class FleetViews {

    private final CategoryViews categories;
    private final CapacityViews capacities;
    private final OneWayOccupations occupations;

    FleetViews(CategoryViews categories, CapacityViews capacities, OneWayOccupations occupations) {
        this.categories = categories;
        this.capacities = capacities;
        this.occupations = occupations;
    }

    /**
     * Records a category the Fleet created or changed.
     *
     * @param code                ACRISS code
     * @param name                name of the category
     * @param minimumAge          minimum driver age
     * @param minimumLicenseYears minimum years since the driving licence was issued
     * @param changedAt           when the Fleet changed it
     */
    @Transactional
    public void categoryChanged(String code, String name, int minimumAge, int minimumLicenseYears, Instant changedAt) {
        categories.withCode(code).ifPresentOrElse(
                category -> category.change(name, minimumAge, minimumLicenseYears, changedAt),
                () -> categories.add(CategoryView.of(code, name, minimumAge, minimumLicenseYears, changedAt)));
    }

    /**
     * Records the capacity of a category at a station, which replaces the previous one. A capacity published after
     * the return of a one-way vehicle no longer counts that vehicle, so its open occupation stops counting (ADR-35).
     *
     * @param stationCode  station code
     * @param categoryCode ACRISS code of the category
     * @param capacity     vehicles the station can deliver
     * @param changedAt    when the Fleet changed it
     */
    @Transactional
    public void capacityChanged(String stationCode, String categoryCode, int capacity, Instant changedAt) {
        StationCategory id = new StationCategory(stationCode, categoryCode);
        CapacityView view = capacities.lock(id).orElse(null);
        if (view == null) {
            view = CapacityView.of(id, capacity, changedAt);
            capacities.add(view);
        } else {
            view.change(capacity, changedAt);
        }
        occupations.capacityPublished(id, view.changedAt());
    }
}
