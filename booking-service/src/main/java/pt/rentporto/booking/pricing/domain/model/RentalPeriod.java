package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.stream.LongStream;

/**
 * Pick-up and return instants of a rental. A rental is charged in days of 24 hours, with 59 minutes of tolerance:
 * a return up to 59 minutes after the end of a day does not start another one.
 *
 * @param pickupAt when the vehicle is picked up
 * @param returnAt when the vehicle is returned; after the pick-up
 */
@Embeddable
public record RentalPeriod(
        @Column(name = "pickup_at", nullable = false) Instant pickupAt,
        @Column(name = "return_at", nullable = false) Instant returnAt) {

    /** Time zone of the stations, which decides the date of each day of a rental. */
    public static final ZoneId STATIONS_ZONE = ZoneId.of("Europe/Lisbon");

    private static final long MINUTES_PER_DAY = 24 * 60;
    private static final long TOLERANCE_MINUTES = 59;

    public RentalPeriod {
        Objects.requireNonNull(pickupAt, "pickupAt");
        Objects.requireNonNull(returnAt, "returnAt");
        if (!returnAt.isAfter(pickupAt)) {
            throw new IllegalArgumentException("returnAt must be after pickupAt");
        }
    }

    /**
     * Days charged: at least one, and one more for each started day beyond the tolerance.
     *
     * @return the days charged
     */
    public int days() {
        long minutes = Duration.between(pickupAt, returnAt).toMinutes();
        return (int) Math.max(1, Math.ceilDiv(minutes - TOLERANCE_MINUTES, MINUTES_PER_DAY));
    }

    /**
     * The date, at the stations, on which each charged day starts.
     *
     * @return one date per charged day, in order
     */
    public List<LocalDate> chargedDates() {
        return LongStream.range(0, days())
                .mapToObj(day -> pickupAt.plus(Duration.ofDays(day)).atZone(STATIONS_ZONE).toLocalDate())
                .toList();
    }

    /**
     * Date of the pick-up at the stations.
     *
     * @return the date
     */
    public LocalDate pickupDate() {
        return pickupAt.atZone(STATIONS_ZONE).toLocalDate();
    }
}
