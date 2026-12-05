package pt.rentporto.booking.reservation.domain.model;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What a reservation books, as the pricing module issued it.
 *
 * @param quoteId       quote identifier
 * @param categoryCode  ACRISS code of the category
 * @param pickupStation code of the pick-up station
 * @param returnStation code of the return station
 * @param period        pick-up and return
 * @param totalCents    total to pay in advance, in cents
 */
public record BookedQuote(
        UUID quoteId, String categoryCode, String pickupStation, String returnStation, BookingPeriod period,
        long totalCents) {

    public BookedQuote {
        Objects.requireNonNull(quoteId, "quoteId");
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(pickupStation, "pickupStation");
        Objects.requireNonNull(returnStation, "returnStation");
        Objects.requireNonNull(period, "period");
        if (totalCents < 0) {
            throw new IllegalArgumentException("totalCents must be >= 0, was " + totalCents);
        }
    }

    /**
     * Tells whether the vehicle is returned at another station.
     *
     * @return {@code true} for a one-way rental
     */
    public boolean oneWay() {
        return !pickupStation.equals(returnStation);
    }

    /**
     * Days the reservation takes up at its pick-up station: the days of the period; for a one-way rental, every day
     * from the pick-up to the end of the booking horizon, or to the return if it is later, because the vehicle does
     * not come back to the station (ADR-35).
     *
     * @param zone  time zone of the stations
     * @param today current day at the stations
     * @return the days, in ascending order
     */
    public List<LocalDate> daysTakenUp(ZoneId zone, LocalDate today) {
        List<LocalDate> days = period.days(zone);
        if (!oneWay()) {
            return days;
        }
        LocalDate horizonEnd = today.plusDays(Reservation.BOOKING_HORIZON.toDays());
        LocalDate last = days.getLast().isAfter(horizonEnd) ? days.getLast() : horizonEnd;
        return days.getFirst().datesUntil(last.plusDays(1)).toList();
    }

    /**
     * Station and category the reservation takes up.
     *
     * @return the pick-up station and the category
     */
    public StationCategory stationCategory() {
        return new StationCategory(pickupStation, categoryCode);
    }
}
