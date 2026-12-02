package pt.rentporto.booking.pricing.domain.exception;

import java.util.UUID;import pt.rentporto.web.error.BusinessException;

/**
 * A quote that was never issued.
 */
public class QuoteNotFoundException extends BusinessException {

    public QuoteNotFoundException(UUID quoteId) {
        super("QUOTE_NOT_FOUND", Category.NOT_FOUND, "There is no quote " + quoteId);
    }
}
