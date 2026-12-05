package pt.rentporto.booking.reservation.domain.model;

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
     * Station and category the reservation takes up.
     *
     * @return the pick-up station and the category
     */
    public StationCategory stationCategory() {
        return new StationCategory(pickupStation, categoryCode);
    }
}
