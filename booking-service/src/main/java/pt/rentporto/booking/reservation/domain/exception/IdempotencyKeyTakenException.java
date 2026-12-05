package pt.rentporto.booking.reservation.domain.exception;

/**
 * Another request of the same customer with the same idempotency key stored its reservation first. The request that
 * gets it reads that reservation instead.
 */
public class IdempotencyKeyTakenException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param key the idempotency key
     */
    public IdempotencyKeyTakenException(String key) {
        super("A reservation was already created with the idempotency key " + key);
    }
}
