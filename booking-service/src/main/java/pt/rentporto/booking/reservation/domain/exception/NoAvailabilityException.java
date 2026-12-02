package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * No vehicle of the category left at the station on one of the days of the reservation.
 */
public class NoAvailabilityException extends BusinessException {

    public NoAvailabilityException(String stationCode, String categoryCode) {
        super("NO_AVAILABILITY", Category.CONFLICT,
                "There is no " + categoryCode + " left at " + stationCode + " for the period");
    }
}
