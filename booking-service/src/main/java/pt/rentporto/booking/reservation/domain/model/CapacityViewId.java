package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;
import java.util.Objects;

/**
 * A category at a station on a day.
 *
 * @param stationCode  code of the station
 * @param categoryCode ACRISS code of the category
 * @param day          day, at the stations
 */
@Embeddable
public record CapacityViewId(
        @Column(name = "station_code", nullable = false) String stationCode,
        @Column(name = "category_code", nullable = false) String categoryCode,
        @Column(name = "day", nullable = false) LocalDate day) {

    public CapacityViewId {
        Objects.requireNonNull(stationCode, "stationCode");
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(day, "day");
    }
}
