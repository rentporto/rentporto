package pt.rentporto.booking.pricing.domain.exception;

/**
 * Another request with the same idempotency key stored its quote first. The request that gets it reads that quote
 * instead.
 */
public class IdempotencyKeyTakenException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param key the idempotency key
     */
    public IdempotencyKeyTakenException(String key) {
        super("A quote was already issued with the idempotency key " + key);
    }
}
