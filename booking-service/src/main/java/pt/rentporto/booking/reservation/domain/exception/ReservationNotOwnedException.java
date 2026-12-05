package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The reservation belongs to another customer (403).
 */
public class ReservationNotOwnedException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param reservationId reservation identifier
     */
    public ReservationNotOwnedException(UUID reservationId) {
        super("RESERVATION_NOT_OWNED", Category.FORBIDDEN,
                "The reservation " + reservationId + " belongs to another customer");
    }
}
