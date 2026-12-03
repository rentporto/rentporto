package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The category was not published by the Fleet (422).
 */
public class UnknownCategoryException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code ACRISS code of the category
     */
    public UnknownCategoryException(String code) {
        super("UNKNOWN_CATEGORY", Category.UNPROCESSABLE, "The Fleet has not published the category " + code);
    }
}
