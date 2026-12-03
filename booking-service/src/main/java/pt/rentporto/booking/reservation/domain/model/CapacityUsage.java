package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Vehicles of a category already reserved at a station on one day. The reservations add to it; the availability
 * subtracts it from the capacity of the station.
 */
@Entity
@Table(name = "capacity_usage", schema = "reservation")
public class CapacityUsage {

    @EmbeddedId
    private Key id;

    @Column(name = "reserved", nullable = false)
    private int reserved;

    protected CapacityUsage() {
    }

    /**
     * Records the vehicles reserved on a day.
     *
     * @param stationCategory station and category
     * @param day             the day
     * @param reserved        vehicles reserved; not negative
     * @return the usage
     */
    public static CapacityUsage of(StationCategory stationCategory, LocalDate day, int reserved) {
        if (reserved < 0) {
            throw new IllegalArgumentException("reserved must be >= 0, was " + reserved);
        }
        CapacityUsage usage = new CapacityUsage();
        usage.id = new Key(stationCategory, day);
        usage.reserved = reserved;
        return usage;
    }

    public StationCategory stationCategory() {
        return id.stationCategory();
    }

    public LocalDate day() {
        return id.day();
    }

    public int reserved() {
        return reserved;
    }

    /**
     * Station, category and day.
     *
     * @param stationCategory station and category
     * @param day             the day
     */
    @Embeddable
    public record Key(
            @Embedded StationCategory stationCategory,
            @Column(name = "day", nullable = false) LocalDate day) {

        public Key {
            Objects.requireNonNull(stationCategory, "stationCategory");
            Objects.requireNonNull(day, "day");
        }
    }
}
