package pt.rentporto.booking.pricing.infrastructure.configuration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.pricing.application.port.FuelPrices;
import pt.rentporto.booking.pricing.domain.model.FuelCharges;
import pt.rentporto.booking.pricing.domain.model.Money;

/**
 * The fuel charges of {@code rentporto.pricing.fuel-price-per-litre-cents} and
 * {@code rentporto.pricing.refuelling-fee-cents}, in the Config Server, so a new fuel price needs no new version of the
 * service.
 */
@Component
@EnableConfigurationProperties(PricingProperties.class)
class ConfiguredFuelPrices implements FuelPrices {

    private final PricingProperties properties;

    ConfiguredFuelPrices(PricingProperties properties) {
        this.properties = properties;
    }

    @Override
    public FuelCharges current() {
        return new FuelCharges(Money.ofCents(properties.fuelPricePerLitreCents()),
                Money.ofCents(properties.refuellingFeeCents()));
    }
}
