package pt.rentporto.booking.payment.infrastructure.resilience4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;

/**
 * The calls to the provider run on a bounded pool, with a timeout and a circuit breaker; each of them ends in
 * {@code PROVIDER_UNAVAILABLE}, while an answer, even a declined card, goes through.
 */
class Resilience4jProviderCallsTest {

    private static final Duration TIMEOUT = Duration.ofMillis(200);

    private final CircuitBreaker breaker =
            CircuitBreaker.of(Resilience4jProviderCalls.CIRCUIT_BREAKER, Resilience4jProviderCalls.BREAKER);
    private final Resilience4jProviderCalls calls =
            new Resilience4jProviderCalls(breaker, new ProviderCallsProperties(TIMEOUT, 2, 1));

    @AfterEach
    void stop() {
        calls.destroy();
    }

    @Test
    void anAnswerWithinTheTimeoutIsReturnedFromAThreadOfTheBulkhead() {
        String thread = calls.call("charge", () -> Thread.currentThread().getName());

        assertThat(thread).startsWith("payment-provider-");
    }

    @Test
    void aCallWithNoAnswerWithinTheTimeoutIsUnavailableAndItsThreadInterrupted() throws Exception {
        CountDownLatch interrupted = new CountDownLatch(1);
        long started = System.nanoTime();

        assertThatThrownBy(() -> calls.call("charge", () -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
            return "late";
        })).isInstanceOf(PaymentProviderUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "PROVIDER_UNAVAILABLE");

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void aCallBeyondTheThreadsAndTheQueueOfTheBulkheadIsRefusedAtOnce() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Resilience4jProviderCalls slow = new Resilience4jProviderCalls(
                CircuitBreaker.ofDefaults("test"), new ProviderCallsProperties(Duration.ofSeconds(10), 2, 1));
        try (ExecutorService callers = Executors.newFixedThreadPool(3)) {
            for (int i = 0; i < 3; i++) {
                callers.submit(() -> slow.call("charge", () -> await(release)));
            }
            Thread.sleep(300);
            long started = System.nanoTime();

            assertThatThrownBy(() -> slow.call("charge", () -> "fourth"))
                    .isInstanceOf(PaymentProviderUnavailableException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(100));
            release.countDown();
        } finally {
            slow.destroy();
        }
    }

    @Test
    void theCircuitBreakerOpensAfterHalfOfTheCallsGotNoAnswerAndThenCallsNothing() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> calls.call("charge", () -> {
                throw new PaymentProviderUnavailableException("charge");
            })).isInstanceOf(PaymentProviderUnavailableException.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        AtomicInteger called = new AtomicInteger();

        assertThatThrownBy(() -> calls.call("charge", called::incrementAndGet))
                .isInstanceOf(PaymentProviderUnavailableException.class);
        assertThat(called).hasValue(0);
    }

    @Test
    void afterTheWaitASingleCallGoesThroughAndItsAnswerClosesTheCircuitBreaker() throws Exception {
        breaker.transitionToOpenState();
        breaker.transitionToHalfOpenState();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Resilience4jProviderCalls patient =
                new Resilience4jProviderCalls(breaker, new ProviderCallsProperties(Duration.ofSeconds(10), 2, 1));
        try (ExecutorService callers = Executors.newSingleThreadExecutor()) {
            Future<String> trial = callers.submit(() -> patient.call("charge", () -> {
                started.countDown();
                return await(release);
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            AtomicInteger called = new AtomicInteger();

            assertThatThrownBy(() -> patient.call("charge", called::incrementAndGet))
                    .isInstanceOf(PaymentProviderUnavailableException.class);
            assertThat(called).hasValue(0);
            assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);

            release.countDown();
            assertThat(trial.get(5, TimeUnit.SECONDS)).isEqualTo("released");
            assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        } finally {
            release.countDown();
            patient.destroy();
        }
    }

    @Test
    void afterTheWaitASingleCallWithNoAnswerOpensTheCircuitBreakerAgain() {
        breaker.transitionToOpenState();
        breaker.transitionToHalfOpenState();

        assertThatThrownBy(() -> calls.call("charge", () -> {
            throw new PaymentProviderUnavailableException("charge");
        })).isInstanceOf(PaymentProviderUnavailableException.class);

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void anAnswerNeverOpensTheCircuitBreaker() {
        for (int i = 0; i < 10; i++) {
            assertThat(calls.call("charge", () -> "declined")).isEqualTo("declined");
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    private static String await(CountDownLatch release) {
        try {
            release.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return "released";
    }
}
