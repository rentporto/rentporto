package pt.rentporto.booking.pricing.infrastructure.configuration;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the pricing module.
 *
 * @param airportStations codes of the stations at an airport, where the airport fee applies
 */
@ConfigurationProperties("rentporto.pricing")
public record PricingProperties(@DefaultValue("OPO") Set<String> airportStations) {

    public PricingProperties {
        airportStations = Set.copyOf(airportStations);
    }
}
