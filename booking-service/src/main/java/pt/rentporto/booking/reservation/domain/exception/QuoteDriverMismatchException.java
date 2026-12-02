package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;import pt.rentporto.web.error.BusinessException;

/**
 * A quote priced for an age band other than the real one of the driver on the pick-up date.
 */
public class QuoteDriverMismatchException extends BusinessException {

    public QuoteDriverMismatchException(UUID quoteId) {
        super("QUOTE_DRIVER_MISMATCH", Category.UNPROCESSABLE,
                "The quote " + quoteId + " was priced for another age band of the driver");
    }
}
