package pt.rentporto.booking.pricing.infrastructure.config;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.rentporto.booking.pricing.domain.model.PricingSettings;

/**
 * Pricing settings from {@code rentporto.pricing} in {@code config/booking-service.yml}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PricingConfiguration.PricingProperties.class)
class PricingConfiguration {

    @Bean
    PricingSettings pricingSettings(PricingProperties properties) {
        return new PricingSettings(properties.airportStations());
    }

    /**
     * @param airportStations stations where the airport fee applies
     */
    @ConfigurationProperties("rentporto.pricing")
    record PricingProperties(
            @DefaultValue("OPO") Set<String> airportStations) {
    }
}
