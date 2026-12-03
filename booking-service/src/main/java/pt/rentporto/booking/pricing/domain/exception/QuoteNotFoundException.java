package pt.rentporto.booking.pricing.domain.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * There is no quote with the identifier (404).
 */
public class QuoteNotFoundException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param quoteId quote identifier
     */
    public QuoteNotFoundException(UUID quoteId) {
        super("QUOTE_NOT_FOUND", Category.NOT_FOUND, "There is no quote " + quoteId);
    }
}
