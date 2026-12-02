package pt.rentporto.booking.pricing.domain.model;

import java.util.Objects;
import java.util.Set;

/**
 * Settings of the pricing that are not part of the price list a pricing manager edits.
 *
 * @param airportStations   stations where the airport fee applies, at the pick-up or at the return
 */
public record PricingSettings(Set<String> airportStations) {

    public PricingSettings {
        airportStations = Set.copyOf(Objects.requireNonNull(airportStations, "airportStations"));
    }
}
