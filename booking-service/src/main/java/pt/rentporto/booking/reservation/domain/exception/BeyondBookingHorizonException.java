package pt.rentporto.booking.reservation.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A pick-up further away than the booking horizon of 90 days.
 */
public class BeyondBookingHorizonException extends BusinessException {

    public BeyondBookingHorizonException() {
        super("BEYOND_BOOKING_HORIZON", Category.UNPROCESSABLE,
                "A reservation can be made at most 90 days before the pick-up");
    }
}
