package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A period whose return is not after its pick-up.
 */
public class InvalidRentalPeriodException extends BusinessException {

    public InvalidRentalPeriodException() {
        super("INVALID_RENTAL_PERIOD", Category.UNPROCESSABLE, "The return must be after the pick-up");
    }
}
