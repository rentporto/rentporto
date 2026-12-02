package pt.rentporto.booking.reservation.infrastructure.client;

import feign.Request;
import feign.Retryer;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;

/**
 * Settings of the customer client: 2 s to connect and to answer, while the customer waits for the booking, and no
 * repetition, which is left to the customer and guarded by the circuit breaker. Not a {@code @Configuration}, so that
 * it only applies to this client.
 */
class CustomerClientConfiguration {

    @Bean
    Request.Options customerOptions() {
        return new Request.Options(2, TimeUnit.SECONDS, 2, TimeUnit.SECONDS, true);
    }

    @Bean
    Retryer customerRetryer() {
        return Retryer.NEVER_RETRY;
    }
}
