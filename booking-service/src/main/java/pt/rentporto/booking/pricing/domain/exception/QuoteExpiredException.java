package pt.rentporto.booking.pricing.domain.exception;

import java.util.UUID;import pt.rentporto.web.error.BusinessException;

/**
 * A quote read after its 15 minutes of validity.
 */
public class QuoteExpiredException extends BusinessException {

    public QuoteExpiredException(UUID quoteId) {
        super("QUOTE_EXPIRED", Category.CONFLICT, "The quote " + quoteId + " has expired");
    }
}
