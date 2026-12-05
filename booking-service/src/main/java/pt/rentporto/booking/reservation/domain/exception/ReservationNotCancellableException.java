package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.web.error.BusinessException;

/**
 * Only a confirmed reservation whose pick-up has not come yet can be cancelled (409).
 */
public class ReservationNotCancellableException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param reservationId reservation identifier
     * @param status        its current state
     */
    public ReservationNotCancellableException(UUID reservationId, ReservationStatus status) {
        super("RESERVATION_NOT_CANCELLABLE", Category.CONFLICT,
                "The reservation " + reservationId + " cannot be cancelled in " + status
                        + "; only a confirmed reservation before its pick-up can");
    }
}
