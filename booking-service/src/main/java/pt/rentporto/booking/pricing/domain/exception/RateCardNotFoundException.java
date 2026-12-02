package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A category without a rate card.
 */
public class RateCardNotFoundException extends BusinessException {

    public RateCardNotFoundException(String categoryCode) {
        super("RATE_CARD_NOT_FOUND", Category.NOT_FOUND, "The category " + categoryCode + " has no rate card");
    }
}
