package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.repository.Quotes;

/**
 * Quotes in the {@code pricing} schema. A new quote is flushed at once, so that two requests with the same
 * idempotency key fail here, as a domain exception.
 */
@Repository
class JpaQuotes implements Quotes {

    static final String IDEMPOTENCY_KEY = "quotes_idempotency_key_key";

    private final EntityManager entityManager;

    JpaQuotes(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Quote> withId(UUID quoteId) {
        return Optional.ofNullable(entityManager.find(Quote.class, quoteId));
    }

    @Override
    public Optional<Quote> withIdempotencyKey(String idempotencyKey) {
        return entityManager.createQuery("SELECT q FROM Quote q WHERE q.idempotencyKey = :key", Quote.class)
                .setParameter("key", idempotencyKey)
                .getResultStream()
                .findFirst();
    }

    @Override
    public void add(Quote quote) {
        try {
            entityManager.persist(quote);
            entityManager.flush();
        } catch (PersistenceException e) {
            if (IDEMPOTENCY_KEY.equals(constraintName(e))) {
                throw new IdempotencyKeyTakenException(quote.idempotencyKey());
            }
            throw e;
        }
    }

    private static String constraintName(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
        }
        return null;
    }
}
