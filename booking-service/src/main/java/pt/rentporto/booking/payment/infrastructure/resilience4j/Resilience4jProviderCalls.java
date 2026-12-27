package pt.rentporto.booking.payment.infrastructure.resilience4j;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.port.ProviderCalls;

/**
 * Protects the service from a slow payment provider (ADR-02, ADR-29, ADR-42):
 * <ul>
 *   <li><b>bulkhead</b>: the calls run on their own pool of {@code threads}, with a queue of {@code queue}; one more
 *       is refused at once, so a slow provider never takes the threads of search and quotes;</li>
 *   <li><b>timeout</b>: a call with no answer within {@code timeout} is abandoned and its thread interrupted;</li>
 *   <li><b>circuit breaker</b> {@code payment-provider}: opens when half of the last ten calls, at least five, got no
 *       answer. After 30 s it lets a single call through, whose answer closes it and whose failure opens it again. A
 *       declined card is an answer, not a failure. It is created when the service starts, in the registry whose
 *       metrics feed the dashboard (ADR-26).</li>
 * </ul>
 * Each of the three ends in {@link PaymentProviderUnavailableException}. There are no retries (ADR-29).
 */
@Component
@EnableConfigurationProperties(ProviderCallsProperties.class)
class Resilience4jProviderCalls implements ProviderCalls, DisposableBean {

    static final String CIRCUIT_BREAKER = "payment-provider";

    private static final Logger LOG = LoggerFactory.getLogger(Resilience4jProviderCalls.class);

    static final CircuitBreakerConfig BREAKER = CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .permittedNumberOfCallsInHalfOpenState(1)
            .recordExceptions(PaymentProviderUnavailableException.class)
            .build();

    private final CircuitBreaker circuitBreaker;
    private final ThreadPoolExecutor bulkhead;
    private final Duration timeout;

    @Autowired
    Resilience4jProviderCalls(Resilience4JCircuitBreakerFactory factory, ProviderCallsProperties properties) {
        this(factory.getCircuitBreakerRegistry().circuitBreaker(CIRCUIT_BREAKER, BREAKER), properties);
    }

    Resilience4jProviderCalls(CircuitBreaker circuitBreaker, ProviderCallsProperties properties) {
        this.circuitBreaker = circuitBreaker;
        this.bulkhead = new ThreadPoolExecutor(properties.threads(), properties.threads(), 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(properties.queue()),
                Thread.ofPlatform().name(CIRCUIT_BREAKER + "-", 1).factory(),
                new ThreadPoolExecutor.AbortPolicy());
        this.timeout = properties.timeout();
    }

    @Override
    public <T> T call(String operation, Supplier<T> call) {
        try {
            return circuitBreaker.executeSupplier(() -> callWithinTimeout(operation, call));
        } catch (CallNotPermittedException e) {
            LOG.warn("Payment provider {}: the circuit breaker is open", operation);
            throw new PaymentProviderUnavailableException(operation);
        }
    }

    private <T> T callWithinTimeout(String operation, Supplier<T> call) {
        Future<T> answer;
        try {
            answer = bulkhead.submit(call::get);
        } catch (RejectedExecutionException e) {
            LOG.warn("Payment provider {}: the bulkhead is full", operation);
            throw new PaymentProviderUnavailableException(operation);
        }
        try {
            return answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            answer.cancel(true);
            LOG.warn("Payment provider {}: no answer within {}", operation, timeout);
            throw new PaymentProviderUnavailableException(operation);
        } catch (InterruptedException e) {
            answer.cancel(true);
            Thread.currentThread().interrupt();
            throw new PaymentProviderUnavailableException(operation);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    @Override
    public Duration timeout() {
        return timeout;
    }

    @Override
    public void destroy() {
        bulkhead.shutdownNow();
    }
}
