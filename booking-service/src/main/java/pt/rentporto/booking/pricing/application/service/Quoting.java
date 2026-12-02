package pt.rentporto.booking.pricing.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.domain.exception.DuplicateQuoteException;
import pt.rentporto.booking.pricing.domain.exception.NotInPriceListException;
import pt.rentporto.booking.pricing.domain.exception.PickupInThePastException;
import pt.rentporto.booking.pricing.domain.exception.QuoteNotFoundException;
import pt.rentporto.booking.pricing.domain.model.ContractTerms;
import pt.rentporto.booking.pricing.domain.model.PriceList;
import pt.rentporto.booking.pricing.domain.model.PricingSettings;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.domain.repository.IssuedQuotes;
import pt.rentporto.booking.pricing.domain.repository.PriceLists;
import pt.rentporto.booking.pricing.domain.repository.RateCards;
import pt.rentporto.booking.pricing.domain.service.PriceCalculator;

/**
 * Issues quotes from the current price list and serves them to the other modules while they are valid.
 */
@Service
public class Quoting implements PricingApi {

    private final RateCards rateCards;
    private final PriceLists priceLists;
    private final IssuedQuotes quotes;
    private final PricingSettings settings;
    private final Clock clock;
    private final TransactionTemplate transaction;

    Quoting(RateCards rateCards, PriceLists priceLists, IssuedQuotes quotes, PricingSettings settings, Clock clock,
            TransactionTemplate transaction) {
        this.rateCards = rateCards;
        this.priceLists = priceLists;
        this.quotes = quotes;
        this.settings = settings;
        this.clock = clock;
        this.transaction = transaction;
    }

    /**
     * Issues a quote valid for 15 minutes. A request repeated with the same idempotency key gets the same quote.
     *
     * @param request        what the customer asks
     * @param idempotencyKey key of the request, or {@code null}
     * @return the quote
     * @throws PickupInThePastException if the pick-up has passed
     * @throws NotInPriceListException  if the category, an extra or the coverage is not in the price list
     */
    public Quote issue(RentalRequest request, String idempotencyKey) {
        try {
            return transaction.execute(status -> issueOnce(request, idempotencyKey));
        } catch (DuplicateQuoteException e) {
            return transaction.execute(status -> issueOnce(request, idempotencyKey));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PricedQuote validQuote(UUID quoteId) {
        Quote quote = quotes.withId(quoteId).orElseThrow(() -> new QuoteNotFoundException(quoteId));
        quote.checkValidAt(clock.instant());
        ContractTerms terms = quote.terms();
        return new PricedQuote(quote.id(), quote.categoryCode(), quote.pickupStation(), quote.returnStation(),
                quote.period().pickupAt(), quote.period().returnAt(), quote.driverAgeBand().name(),
                quote.total().cents(),
                new Terms(terms.dailyRate().cents(),
                        terms.extras().stream()
                                .map(extra -> new TermsExtra(
                                        extra.code(), extra.pricePerDay().cents(), extra.cap().cents()))
                                .toList(),
                        terms.coverage().name(), terms.excess().cents(), terms.deposit().cents(),
                        terms.fuelPricePerLitre().cents(), terms.refuellingFee().cents()));
    }

    private Quote issueOnce(RentalRequest request, String idempotencyKey) {
        if (idempotencyKey != null) {
            Optional<Quote> issued = quotes.withIdempotencyKey(idempotencyKey);
            if (issued.isPresent()) {
                return issued.get();
            }
        }
        Instant now = clock.instant();
        if (!request.period().pickupAt().isAfter(now)) {
            throw new PickupInThePastException();
        }
        RateCard rateCard = rateCards.forCategory(request.categoryCode())
                .orElseThrow(() -> new NotInPriceListException("rate for the category " + request.categoryCode()));
        PriceList priceList = new PriceList(rateCard, priceLists.seasons(), priceLists.fees(), priceLists.extras(),
                priceLists.coverages(), settings);
        Quote quote = Quote.issue(
                UUID.randomUUID(), request, PriceCalculator.price(request, priceList), now, idempotencyKey);
        quotes.add(quote);
        return quote;
    }
}
