package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A quote asks for an extra that is not in the price list (422).
 */
public class UnknownExtraException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code extra code
     */
    public UnknownExtraException(String code) {
        super("UNKNOWN_EXTRA", Category.UNPROCESSABLE, "The extra " + code + " is not offered");
    }
}
