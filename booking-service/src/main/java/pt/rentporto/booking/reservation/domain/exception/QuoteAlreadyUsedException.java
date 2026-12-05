package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * Another reservation already booked the quote (409).
 */
public class QuoteAlreadyUsedException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param quoteId quote identifier
     */
    public QuoteAlreadyUsedException(UUID quoteId) {
        super("QUOTE_ALREADY_USED", Category.CONFLICT, "The quote " + quoteId + " was already booked");
    }
}
