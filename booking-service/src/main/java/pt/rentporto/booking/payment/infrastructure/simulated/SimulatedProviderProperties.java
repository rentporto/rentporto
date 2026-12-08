package pt.rentporto.booking.payment.infrastructure.simulated;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the simulated payment provider.
 *
 * @param slowResponse how long {@code card_slow} keeps the caller waiting before failing; longer than the timeout of
 *                     the calls to the provider
 */
@ConfigurationProperties("rentporto.payment.simulated-provider")
record SimulatedProviderProperties(@DefaultValue("10s") Duration slowResponse) {
}
