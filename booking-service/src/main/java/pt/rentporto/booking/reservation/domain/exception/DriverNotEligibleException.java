package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A driver who, on the pick-up date, does not have the age or the years of licence the category asks for, or whose
 * licence is not valid.
 */
public class DriverNotEligibleException extends BusinessException {

    public DriverNotEligibleException(String categoryCode) {
        super("DRIVER_NOT_ELIGIBLE", Category.UNPROCESSABLE,
                "The driver cannot book the category " + categoryCode + " on the pick-up date");
    }
}
