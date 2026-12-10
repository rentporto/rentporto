package pt.rentporto.booking.payment.application.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The card of the reservation declined the deposit; the vehicle must not be handed over (422).
 */
public class DepositDeclinedException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param reservationId reservation whose card declined it
     */
    public DepositDeclinedException(UUID reservationId) {
        super("DEPOSIT_DECLINED", Category.UNPROCESSABLE,
                "The card of the reservation " + reservationId + " declined the deposit");
    }
}
