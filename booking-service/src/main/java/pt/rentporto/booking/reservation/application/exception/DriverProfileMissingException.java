package pt.rentporto.booking.reservation.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The customer has not filled in the driver profile yet (422).
 */
public class DriverProfileMissingException extends BusinessException {

    /**
     * Creates the exception.
     */
    public DriverProfileMissingException() {
        super("DRIVER_PROFILE_MISSING", Category.UNPROCESSABLE, "Fill in the driver profile before booking");
    }
}
