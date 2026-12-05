package pt.rentporto.booking.reservation.domain.exception;

import java.time.LocalDate;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.web.error.BusinessException;

/**
 * Every vehicle of the category is already reserved at the station on one of the days of the period (409).
 */
public class NoAvailabilityException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param stationCategory station and category
     * @param day             first day with no vehicle free
     */
    public NoAvailabilityException(StationCategory stationCategory, LocalDate day) {
        super("NO_AVAILABILITY", Category.CONFLICT, "No vehicle of the category " + stationCategory.categoryCode()
                + " is available at " + stationCategory.stationCode() + " on " + day);
    }
}
