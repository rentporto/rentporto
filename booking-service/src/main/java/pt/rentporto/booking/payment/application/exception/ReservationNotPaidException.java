package pt.rentporto.booking.payment.application.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * A deposit needs a reservation whose prepayment succeeded and was not refunded (409).
 */
public class ReservationNotPaidException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param reservationId reservation of the deposit
     */
    public ReservationNotPaidException(UUID reservationId) {
        super("RESERVATION_NOT_PAID", Category.CONFLICT, "The reservation " + reservationId
                + " has no prepayment that succeeded and was not refunded");
    }
}
