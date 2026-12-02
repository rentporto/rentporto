package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A quote asks for a coverage that is not in the price list (422).
 */
public class UnknownCoverageException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code coverage code
     */
    public UnknownCoverageException(String code) {
        super("UNKNOWN_COVERAGE", Category.UNPROCESSABLE, "The coverage " + code + " is not offered");
    }
}
