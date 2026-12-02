package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A quote asks for a category that has no rate yet (422).
 */
public class NoRateForCategoryException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code ACRISS code of the category
     */
    public NoRateForCategoryException(String code) {
        super("NO_RATE_FOR_CATEGORY", Category.UNPROCESSABLE, "The category " + code + " has no rate yet");
    }
}
