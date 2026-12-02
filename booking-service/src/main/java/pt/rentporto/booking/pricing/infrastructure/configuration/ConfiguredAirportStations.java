package pt.rentporto.booking.pricing.infrastructure.configuration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.pricing.application.port.AirportStations;

/**
 * The airport stations of {@code rentporto.pricing.airport-stations}, in the Config Server, so a new airport station
 * needs no new version of the service.
 */
@Component
@EnableConfigurationProperties(PricingProperties.class)
class ConfiguredAirportStations implements AirportStations {

    private final PricingProperties properties;

    ConfiguredAirportStations(PricingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isAirport(String stationCode) {
        return properties.airportStations().contains(stationCode);
    }
}
