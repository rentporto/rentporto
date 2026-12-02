package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The category of the rate card differs from the one of the path (422).
 */
public class CategoryCodeMismatchException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param path code in the path
     * @param body code in the body
     */
    public CategoryCodeMismatchException(String path, String body) {
        super("CATEGORY_CODE_MISMATCH", Category.UNPROCESSABLE, "The rate card is of " + body + ", not of " + path);
    }
}
