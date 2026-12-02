package pt.rentporto.booking.pricing.domain.exception;

/**
 * Another request with the same idempotency key issued its quote first; reading that quote answers this request.
 */
public class DuplicateQuoteException extends RuntimeException {

    public DuplicateQuoteException(String idempotencyKey, Throwable cause) {
        super("A quote was already issued with the idempotency key " + idempotencyKey, cause);
    }
}
