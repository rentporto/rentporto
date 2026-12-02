package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;import pt.rentporto.web.error.BusinessException;

/**
 * A reservation that does not exist, or that belongs to another customer.
 */
public class ReservationNotFoundException extends BusinessException {

    public ReservationNotFoundException(UUID reservationId) {
        super("RESERVATION_NOT_FOUND", Category.NOT_FOUND, "There is no reservation " + reservationId);
    }
}
