package pt.rentporto.booking.reservation.infrastructure.client;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.rentporto.booking.reservation.application.exception.DriverProfileMissingException;

/**
 * Clients of the other services. The circuit breaker of the customers opens when half of the last ten calls failed,
 * at least five of them, and lets a call through again after 30 s; a customer without a driver profile is an answer,
 * not a failure. The time limit is above the timeout of the client, which is the one that applies. The circuit
 * breaker is created when the service starts, so that its state is in the metrics before the first booking (ADR-26).
 */
@Configuration(proxyBeanMethods = false)
@EnableFeignClients(clients = CustomerClient.class)
class ClientConfiguration {

    static final String CUSTOMERS = "customers";

    private static final CircuitBreakerConfig CUSTOMERS_BREAKER = CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .ignoreExceptions(DriverProfileMissingException.class)
            .build();

    @Bean
    Customizer<Resilience4JCircuitBreakerFactory> customersCircuitBreaker() {
        return factory -> factory.configure(builder -> builder
                .circuitBreakerConfig(CUSTOMERS_BREAKER)
                .timeLimiterConfig(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(3)).build()),
                CUSTOMERS);
    }

    @Bean
    ApplicationRunner customersCircuitBreakerAtStartup(Resilience4JCircuitBreakerFactory factory) {
        return arguments -> factory.getCircuitBreakerRegistry().circuitBreaker(CUSTOMERS, CUSTOMERS_BREAKER);
    }
}
