package pt.rentporto.booking.pricing.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * What a customer asks a quote for.
 *
 * @param categoryCode    ACRISS code of the category
 * @param pickupStation   code of the pick-up station
 * @param returnStation   code of the return station; another one makes the rental one-way
 * @param period          pick-up and return
 * @param driverBirthDate date of birth of the driver, which decides the age band
 * @param extras          extras chosen, possibly none
 * @param coverage        coverage chosen
 */
public record RentalRequest(
        String categoryCode,
        String pickupStation,
        String returnStation,
        RentalPeriod period,
        LocalDate driverBirthDate,
        List<ExtraChoice> extras,
        CoverageCode coverage) {

    public RentalRequest {
        Objects.requireNonNull(categoryCode, "categoryCode");
        Objects.requireNonNull(pickupStation, "pickupStation");
        Objects.requireNonNull(returnStation, "returnStation");
        Objects.requireNonNull(period, "period");
        Objects.requireNonNull(driverBirthDate, "driverBirthDate");
        extras = List.copyOf(Objects.requireNonNull(extras, "extras"));
        Objects.requireNonNull(coverage, "coverage");
    }

    public boolean oneWay() {
        return !pickupStation.equals(returnStation);
    }
}
