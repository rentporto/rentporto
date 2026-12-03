package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.pricing.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.pricing.domain.model.Quote;

/**
 * Issued quotes. Implemented in the infrastructure.
 */
public interface Quotes {

    /**
     * Finds a quote.
     *
     * @param quoteId quote identifier
     * @return the quote, if there is one
     */
    Optional<Quote> withId(UUID quoteId);

    /**
     * Finds the quote issued with an idempotency key.
     *
     * @param idempotencyKey the key
     * @return the quote, if one was issued with it
     */
    Optional<Quote> withIdempotencyKey(String idempotencyKey);

    /**
     * Stores a new quote.
     *
     * @param quote the quote
     * @throws IdempotencyKeyTakenException if another quote with the same key was stored first
     */
    void add(Quote quote);
}
