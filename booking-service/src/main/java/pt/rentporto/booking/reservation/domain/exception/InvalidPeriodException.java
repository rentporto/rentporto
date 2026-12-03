package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The return is not after the pick-up (422).
 */
public class InvalidPeriodException extends BusinessException {

    /**
     * Creates the exception.
     */
    public InvalidPeriodException() {
        super("INVALID_PERIOD", Category.UNPROCESSABLE, "The return must be after the pick-up");
    }
}
