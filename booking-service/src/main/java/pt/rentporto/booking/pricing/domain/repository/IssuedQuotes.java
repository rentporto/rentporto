package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.pricing.domain.model.Quote;

/**
 * Quotes issued.
 */
public interface IssuedQuotes {

    Optional<Quote> withId(UUID quoteId);

    Optional<Quote> withIdempotencyKey(String idempotencyKey);

    /**
     * Stores a new quote.
     *
     * @param quote the quote
     * @throws pt.rentporto.booking.pricing.domain.exception.DuplicateQuoteException if another quote has its
     *                                                                               idempotency key
     */
    void add(Quote quote);
}
