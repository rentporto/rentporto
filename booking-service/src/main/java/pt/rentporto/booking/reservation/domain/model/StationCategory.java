package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Objects;

/**
 * A vehicle category at a station.
 *
 * @param stationCode  station code, e.g. {@code OPO}
 * @param categoryCode ACRISS code of the category, e.g. {@code ECMR}
 */
@Embeddable
public record StationCategory(
        @Column(name = "station_code", nullable = false) String stationCode,
        @Column(name = "category_code", nullable = false) String categoryCode) {

    public StationCategory {
        Objects.requireNonNull(stationCode, "stationCode");
        Objects.requireNonNull(categoryCode, "categoryCode");
    }
}
