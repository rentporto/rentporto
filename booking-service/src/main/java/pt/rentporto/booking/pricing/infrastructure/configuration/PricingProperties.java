package pt.rentporto.booking.pricing.infrastructure.configuration;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the pricing module.
 *
 * @param airportStations        codes of the stations at an airport, where the airport fee applies
 * @param fuelPricePerLitreCents price charged per missing litre of fuel, in cents
 * @param refuellingFeeCents     service fee charged when the vehicle is returned with less fuel, in cents
 */
@ConfigurationProperties("rentporto.pricing")
public record PricingProperties(
        @DefaultValue("OPO") Set<String> airportStations,
        @DefaultValue("215") long fuelPricePerLitreCents,
        @DefaultValue("2500") long refuellingFeeCents) {

    public PricingProperties {
        airportStations = Set.copyOf(airportStations);
    }
}
