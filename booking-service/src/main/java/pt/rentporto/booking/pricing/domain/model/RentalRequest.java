package pt.rentporto.booking.pricing.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import pt.rentporto.booking.pricing.domain.exception.DuplicateCodeException;

/**
 * What a customer wants to rent, as a quote needs it.
 *
 * @param categoryCode  ACRISS code of the category
 * @param pickupStation code of the pick-up station
 * @param returnStation code of the return station
 * @param pickupAt      pick-up instant
 * @param returnAt      return instant; after the pick-up
 * @param pickupDay     day of the pick-up at the stations, from which each day of the rental is counted
 * @param driverAgeBand age band of the driver on the day of the pick-up
 * @param coverage      coverage chosen
 * @param extras        extras chosen, each code at most once
 */
public record RentalRequest(
        String categoryCode,
        String pickupStation,
        String returnStation,
        Instant pickupAt,
        Instant returnAt,
        LocalDate pickupDay,
        DriverAgeBand driverAgeBand,
        CoverageCode coverage,
        List<ExtraChoice> extras) {

    public RentalRequest {
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(pickupStation, "pickupStation");
        Objects.requireNonNull(returnStation, "returnStation");
        Objects.requireNonNull(pickupAt, "pickupAt");
        Objects.requireNonNull(returnAt, "returnAt");
        Objects.requireNonNull(pickupDay, "pickupDay");
        Objects.requireNonNull(driverAgeBand, "driverAgeBand");
        Objects.requireNonNull(coverage, "coverage");
        extras = List.copyOf(extras);
        if (!returnAt.isAfter(pickupAt)) {
            throw new IllegalArgumentException("returnAt must be after pickupAt");
        }
        Set<String> codes = new HashSet<>();
        for (ExtraChoice extra : extras) {
            if (!codes.add(extra.code())) {
                throw new DuplicateCodeException(extra.code());
            }
        }
    }
}
