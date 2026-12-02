package pt.rentporto.booking.reservation.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * The quote a customer books, as Pricing issued it: valid, immutable, and with the terms that the reservation freezes
 * (ADR-09).
 *
 * @param quoteId       identifier of the quote
 * @param categoryCode  ACRISS code of the category
 * @param pickupStation code of the pick-up station
 * @param returnStation code of the return station
 * @param period        pick-up and return
 * @param driverAgeBand age band the quote was priced for
 * @param total         amount to prepay
 * @param terms         contract terms
 */
public record Quote(
        UUID quoteId,
        String categoryCode,
        String pickupStation,
        String returnStation,
        RentalPeriod period,
        DriverAgeBand driverAgeBand,
        Money total,
        ContractTerms terms) {

    public Quote {
        Objects.requireNonNull(quoteId, "quoteId");
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(pickupStation, "pickupStation");
        Objects.requireNonNull(returnStation, "returnStation");
        Objects.requireNonNull(period, "period");
        Objects.requireNonNull(driverAgeBand, "driverAgeBand");
        Objects.requireNonNull(total, "total");
        Objects.requireNonNull(terms, "terms");
    }

    /**
     * Tells whether the vehicle is returned at another station.
     *
     * @return {@code true} for a one-way rental
     */
    public boolean oneWay() {
        return !pickupStation.equals(returnStation);
    }
}
