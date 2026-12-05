package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * There is no reservation with the identifier, or it belongs to another customer (404).
 */
public class ReservationNotFoundException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param id reservation identifier
     */
    public ReservationNotFoundException(UUID id) {
        super("RESERVATION_NOT_FOUND", Category.NOT_FOUND, "There is no reservation " + id);
    }
}
