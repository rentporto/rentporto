package pt.rentporto.booking.payment.application.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The payments, or the receipt, are of a reservation of another customer (403).
 */
public class PaymentsNotOwnedException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param reservationId reservation identifier
     */
    public PaymentsNotOwnedException(UUID reservationId) {
        super("RESERVATION_NOT_OWNED", Category.FORBIDDEN,
                "The reservation " + reservationId + " belongs to another customer");
    }
}
