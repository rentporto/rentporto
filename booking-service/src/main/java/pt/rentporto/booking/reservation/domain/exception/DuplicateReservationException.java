package pt.rentporto.booking.reservation.domain.exception;

/**
 * Another request with the same idempotency key created its reservation first; reading that reservation answers this
 * request.
 */
public class DuplicateReservationException extends RuntimeException {

    public DuplicateReservationException(String idempotencyKey, Throwable cause) {
        super("A reservation was already created with the idempotency key " + idempotencyKey, cause);
    }
}
