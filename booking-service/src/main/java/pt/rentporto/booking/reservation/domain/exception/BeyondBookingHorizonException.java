package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The pick-up is further ahead than a reservation can be made (422).
 */
public class BeyondBookingHorizonException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param days how many days ahead a pick-up can be booked
     */
    public BeyondBookingHorizonException(long days) {
        super("BEYOND_BOOKING_HORIZON", Category.UNPROCESSABLE,
                "A pick-up can be booked at most " + days + " days ahead");
    }
}
