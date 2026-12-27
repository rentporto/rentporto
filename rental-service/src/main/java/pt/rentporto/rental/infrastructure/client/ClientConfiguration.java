package pt.rentporto.rental.infrastructure.client;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.rentporto.rental.application.exception.DepositDeclinedException;
import pt.rentporto.rental.application.exception.NoVehicleAvailableException;

/**
 * Clients of the other services, each behind its own circuit breaker (ADR-02). A circuit breaker opens when half of
 * the last ten calls failed, at least five of them, and tries again after 30 s; a refused card or a station without a
 * vehicle is an answer, not a failure. The time limits are above the timeouts of the clients, which are the ones that
 * apply, and above the attempts of the fleet client, which count as one call. The circuit breakers are created when
 * the service starts, so that their state is in the metrics before the first pick-up (ADR-26).
 */
@Configuration(proxyBeanMethods = false)
@EnableFeignClients(clients = {FleetClient.class, PaymentClient.class})
class ClientConfiguration {

    static final String PAYMENT = "payment";
    static final String FLEET = "fleet";

    private static final CircuitBreakerConfig PAYMENT_BREAKER = breaker(DepositDeclinedException.class);
    private static final CircuitBreakerConfig FLEET_BREAKER = breaker(NoVehicleAvailableException.class);

    @Bean
    Customizer<Resilience4JCircuitBreakerFactory> paymentCircuitBreaker() {
        return factory -> factory.configure(builder -> builder
                .circuitBreakerConfig(PAYMENT_BREAKER)
                .timeLimiterConfig(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(10)).build()),
                PAYMENT);
    }

    @Bean
    Customizer<Resilience4JCircuitBreakerFactory> fleetCircuitBreaker() {
        return factory -> factory.configure(builder -> builder
                .circuitBreakerConfig(FLEET_BREAKER)
                .timeLimiterConfig(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(20)).build()),
                FLEET);
    }

    @Bean
    ApplicationRunner circuitBreakersAtStartup(Resilience4JCircuitBreakerFactory factory) {
        return arguments -> {
            factory.getCircuitBreakerRegistry().circuitBreaker(PAYMENT, PAYMENT_BREAKER);
            factory.getCircuitBreakerRegistry().circuitBreaker(FLEET, FLEET_BREAKER);
        };
    }

    private static CircuitBreakerConfig breaker(Class<? extends Throwable> answer) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .ignoreExceptions(answer)
                .build();
    }
}
