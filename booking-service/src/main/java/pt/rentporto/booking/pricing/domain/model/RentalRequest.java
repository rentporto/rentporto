package pt.rentporto.booking.pricing.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * What a customer wants to rent, as a quote needs it.
 *
 * @param categoryCode  ACRISS code of the category
 * @param pickupStation code of the pick-up station
 * @param returnStation code of the return station
 * @param pickupAt      pick-up instant
 * @param returnAt      return instant; after the pick-up
 * @param driverAgeBand age band of the driver on the day of the pick-up
 * @param coverage      coverage chosen
 */
public record RentalRequest(
        String categoryCode,
        String pickupStation,
        String returnStation,
        Instant pickupAt,
        Instant returnAt,
        DriverAgeBand driverAgeBand,
        CoverageCode coverage) {

    public RentalRequest {
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(pickupStation, "pickupStation");
        Objects.requireNonNull(returnStation, "returnStation");
        Objects.requireNonNull(pickupAt, "pickupAt");
        Objects.requireNonNull(returnAt, "returnAt");
        Objects.requireNonNull(driverAgeBand, "driverAgeBand");
        Objects.requireNonNull(coverage, "coverage");
        if (!returnAt.isAfter(pickupAt)) {
            throw new IllegalArgumentException("returnAt must be after pickupAt");
        }
    }
}
