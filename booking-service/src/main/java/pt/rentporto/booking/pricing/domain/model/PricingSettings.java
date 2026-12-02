package pt.rentporto.booking.pricing.domain.model;

import java.util.Objects;
import java.util.Set;

/**
 * Settings of the pricing that are not part of the price list a pricing manager edits.
 *
 * @param airportStations   stations where the airport fee applies, at the pick-up or at the return
 * @param fuelPricePerLitre price of each litre missing at the return (full-to-full policy)
 * @param refuellingFee     service fee charged when the vehicle comes back with less fuel
 */
public record PricingSettings(Set<String> airportStations, Money fuelPricePerLitre, Money refuellingFee) {

    public PricingSettings {
        airportStations = Set.copyOf(Objects.requireNonNull(airportStations, "airportStations"));
        Objects.requireNonNull(fuelPricePerLitre, "fuelPricePerLitre");
        Objects.requireNonNull(refuellingFee, "refuellingFee");
    }
}
