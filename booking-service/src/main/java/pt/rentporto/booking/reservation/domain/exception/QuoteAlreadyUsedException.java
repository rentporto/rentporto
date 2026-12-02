package pt.rentporto.booking.reservation.domain.exception;

import java.util.UUID;import pt.rentporto.web.error.BusinessException;

/**
 * A quote that another reservation already booked.
 */
public class QuoteAlreadyUsedException extends BusinessException {

    public QuoteAlreadyUsedException(UUID quoteId) {
        super("QUOTE_ALREADY_USED", Category.CONFLICT, "The quote " + quoteId + " was already booked");
    }
}
