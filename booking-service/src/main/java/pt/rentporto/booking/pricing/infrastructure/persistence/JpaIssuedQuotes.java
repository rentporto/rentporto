package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.exception.DuplicateQuoteException;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.repository.IssuedQuotes;

@Repository
class JpaIssuedQuotes implements IssuedQuotes {

    private final EntityManager entityManager;

    JpaIssuedQuotes(EntityManager entityManager) {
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
        } catch (ConstraintViolationException e) {
            throw new DuplicateQuoteException(quote.idempotencyKey(), e);
        }
    }
}
