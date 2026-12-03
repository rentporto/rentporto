package pt.rentporto.booking.reservation.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import pt.rentporto.booking.reservation.domain.exception.InvalidPeriodException;

/**
 * Period a vehicle is away from its station, from the pick-up to the return.
 *
 * @param pickupAt pick-up instant
 * @param returnAt return instant; after the pick-up
 */
public record BookingPeriod(Instant pickupAt, Instant returnAt) {

    public BookingPeriod {
        Objects.requireNonNull(pickupAt, "pickupAt");
        Objects.requireNonNull(returnAt, "returnAt");
        if (!returnAt.isAfter(pickupAt)) {
            throw new InvalidPeriodException();
        }
    }

    /**
     * Days the vehicle is away, at the stations: every calendar day from the day of the pick-up to the day of the
     * return, both included, so that a vehicle is never counted free on a day it is still out.
     *
     * @param zone time zone of the stations
     * @return the days, in order
     */
    public List<LocalDate> days(ZoneId zone) {
        LocalDate first = LocalDate.ofInstant(pickupAt, zone);
        LocalDate last = LocalDate.ofInstant(returnAt.minusNanos(1), zone);
        return first.datesUntil(last.plusDays(1)).toList();
    }
}
