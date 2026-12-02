package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import pt.rentporto.booking.reservation.domain.exception.InvalidRentalPeriodException;

/**
 * Pick-up and return date-times of a reservation. The days it occupies are those of the stations' time zone.
 *
 * @param pickupAt when the vehicle is picked up
 * @param returnAt when the vehicle is returned; after the pick-up
 */
@Embeddable
public record RentalPeriod(
        @Column(name = "pickup_at", nullable = false) Instant pickupAt,
        @Column(name = "return_at", nullable = false) Instant returnAt) {

    /** Time zone of the stations, which decides the day of each date-time. */
    public static final ZoneId STATIONS_ZONE = ZoneId.of("Europe/Lisbon");

    /**
     * Creates a period.
     *
     * @throws InvalidRentalPeriodException if the return is not after the pick-up
     */
    public RentalPeriod {
        Objects.requireNonNull(pickupAt, "pickupAt");
        Objects.requireNonNull(returnAt, "returnAt");
        if (!returnAt.isAfter(pickupAt)) {
            throw new InvalidRentalPeriodException();
        }
    }

    public LocalDate pickupDate() {
        return pickupAt.atZone(STATIONS_ZONE).toLocalDate();
    }

    public LocalDate returnDate() {
        return returnAt.atZone(STATIONS_ZONE).toLocalDate();
    }
}
