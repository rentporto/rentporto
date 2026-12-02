package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A code appears twice in a list of the price list (422).
 */
public class DuplicateCodeException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code the repeated code
     */
    public DuplicateCodeException(String code) {
        super("DUPLICATE_CODE", Category.UNPROCESSABLE, "The code " + code + " appears more than once");
    }
}
