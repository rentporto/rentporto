package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A quote for a pick-up that has already passed.
 */
public class PickupInThePastException extends BusinessException {

    public PickupInThePastException() {
        super("PICKUP_IN_THE_PAST", Category.UNPROCESSABLE, "The pick-up must be in the future");
    }
}
