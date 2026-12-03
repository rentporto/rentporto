package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The driver does not meet the requirements of the category on the day of the pick-up (422).
 */
public class DriverNotEligibleException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param categoryCode ACRISS code of the category
     * @param reason       requirement the driver does not meet
     */
    public DriverNotEligibleException(String categoryCode, String reason) {
        super("DRIVER_NOT_ELIGIBLE", Category.UNPROCESSABLE,
                "The driver may not drive the category " + categoryCode + ": " + reason);
    }
}
