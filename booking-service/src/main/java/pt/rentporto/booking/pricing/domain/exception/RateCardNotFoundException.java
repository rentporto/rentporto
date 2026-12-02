package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The category has no rate card yet (404).
 */
public class RateCardNotFoundException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param code ACRISS code of the category
     */
    public RateCardNotFoundException(String code) {
        super("RATE_CARD_NOT_FOUND", Category.NOT_FOUND, "There is no rate card for the category " + code);
    }
}
