package pt.rentporto.booking.pricing.domain.exception;

import java.time.Instant;
import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The quote is older than its 15 minutes of validity and can no longer be booked (409).
 */
public class QuoteExpiredException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param quoteId   quote identifier
     * @param expiredAt when the quote expired
     */
    public QuoteExpiredException(UUID quoteId, Instant expiredAt) {
        super("QUOTE_EXPIRED", Category.CONFLICT, "The quote " + quoteId + " expired at " + expiredAt);
    }
}
