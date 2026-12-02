package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A price list that breaks a rule, e.g. two seasons that overlap or two extras with the same code.
 */
public class InvalidPriceListException extends BusinessException {

    public InvalidPriceListException(String reason) {
        super("INVALID_PRICE_LIST", Category.UNPROCESSABLE, reason);
    }
}
