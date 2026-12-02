package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A daily rate of zero (422).
 */
public class InvalidRateException extends BusinessException {

    /**
     * Creates the exception.
     */
    public InvalidRateException() {
        super("INVALID_RATE", Category.UNPROCESSABLE, "The daily rate must be more than zero");
    }
}
