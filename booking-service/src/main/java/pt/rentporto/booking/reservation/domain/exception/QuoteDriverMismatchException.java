package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The quote was priced for an age band other than the one of the driver (422): its young driver fee would be wrong.
 */
public class QuoteDriverMismatchException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param quoteId quote identifier
     */
    public QuoteDriverMismatchException(UUID quoteId) {
        super("QUOTE_DRIVER_MISMATCH", Category.UNPROCESSABLE,
                "The quote " + quoteId + " was priced for another driver age band; ask for a new quote");
    }
}
