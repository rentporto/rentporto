package pt.rentporto.booking.reservation.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A customer who has not filled in the profile with the driving licence yet.
 */
public class DriverProfileMissingException extends BusinessException {

    public DriverProfileMissingException() {
        super("DRIVER_PROFILE_MISSING", Category.UNPROCESSABLE,
                "Fill in your profile with the driving licence before booking");
    }
}
