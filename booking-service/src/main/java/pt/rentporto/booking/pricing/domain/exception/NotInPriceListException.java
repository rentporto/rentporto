package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A quote for something the price list does not have: a category without a rate, an extra or a coverage.
 */
public class NotInPriceListException extends BusinessException {

    public NotInPriceListException(String what) {
        super("NOT_IN_PRICE_LIST", Category.UNPROCESSABLE, "The price list has no " + what);
    }
}
