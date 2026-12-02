package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The cap of an extra is below the price of one day (422).
 */
public class InvalidExtraException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code extra code
     */
    public InvalidExtraException(String code) {
        super("INVALID_EXTRA", Category.UNPROCESSABLE, "The cap of " + code + " is below its price per day");
    }
}
