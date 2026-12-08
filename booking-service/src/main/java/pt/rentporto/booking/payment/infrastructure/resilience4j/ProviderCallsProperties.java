package pt.rentporto.booking.payment.infrastructure.resilience4j;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the calls to the payment provider.
 *
 * @param timeout how long a call may take before it counts as unavailable
 * @param threads threads of the bulkhead, the most calls at the same time
 * @param queue   calls waiting for a thread of the bulkhead; one more is refused at once
 */
@ConfigurationProperties("rentporto.payment.provider")
record ProviderCallsProperties(
        @DefaultValue("5s") Duration timeout,
        @DefaultValue("10") int threads,
        @DefaultValue("20") int queue) {
}
