package pt.rentporto.booking.payment.application.port;

import java.time.Duration;
import java.util.function.Supplier;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;

/**
 * Runs the calls to the payment provider on their own bounded thread pool (bulkhead), with a timeout and the
 * {@code payment-provider} circuit breaker (ADR-02, ADR-29, ADR-42). Implemented in the infrastructure.
 */
public interface ProviderCalls {

    /**
     * Calls the provider.
     *
     * @param operation name of the operation, for the logs and the error, e.g. {@code charge}
     * @param call      the call to the provider
     * @param <T>       type of its answer
     * @return the answer of the provider
     * @throws PaymentProviderUnavailableException if it does not answer within the timeout, the pool is full or the
     *                                             circuit breaker is open
     */
    <T> T call(String operation, Supplier<T> call);

    /**
     * How long a call may take before it is abandoned.
     *
     * @return the timeout of the calls
     */
    Duration timeout();
}
