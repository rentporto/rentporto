package pt.rentporto.booking.pricing.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.pricing.application.port.AirportStations;
import pt.rentporto.booking.pricing.application.port.FuelPrices;
import pt.rentporto.booking.pricing.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.pricing.domain.exception.NoRateForCategoryException;
import pt.rentporto.booking.pricing.domain.exception.QuoteExpiredException;
import pt.rentporto.booking.pricing.domain.exception.QuoteNotFoundException;
import pt.rentporto.booking.pricing.domain.exception.UnknownCoverageException;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.ContractTerms;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
import pt.rentporto.booking.pricing.domain.model.Prices;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.domain.repository.PriceList;
import pt.rentporto.booking.pricing.domain.repository.Quotes;
import pt.rentporto.booking.pricing.domain.repository.RateCards;

/**
 * Issues quotes with the price list as it is at that moment: a rate, season, extra, coverage or fee changed by the
 * pricing manager applies to the next quote, never to one already issued. The rules are the same at every station;
 * only the airport fee depends on whether the pick-up or the return is at an airport station. The other modules read
 * the quotes to book through {@link PricingApi}.
 */
@Service
public class Quoting implements PricingApi {

    private final RateCards rateCards;
    private final PriceList priceList;
    private final Quotes quotes;
    private final AirportStations airports;
    private final FuelPrices fuel;
    private final Clock clock;
    private final TransactionTemplate transaction;

    Quoting(
            RateCards rateCards,
            PriceList priceList,
            Quotes quotes,
            AirportStations airports,
            FuelPrices fuel,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.rateCards = rateCards;
        this.priceList = priceList;
        this.quotes = quotes;
        this.airports = airports;
        this.fuel = fuel;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Issues a quote. A request that repeats the idempotency key of an earlier one gets that quote.
     *
     * @param idempotencyKey  key of the request, or {@code null}
     * @param categoryCode    ACRISS code of the category
     * @param pickupStation   code of the pick-up station
     * @param returnStation   code of the return station
     * @param pickupAt        pick-up instant
     * @param returnAt        return instant
     * @param driverBirthDate date of birth of the driver
     * @param coverage        coverage chosen
     * @param extras          extras chosen, possibly none
     * @return the quote
     * @throws NoRateForCategoryException if the category has no rate
     * @throws UnknownCoverageException   if the coverage is not offered
     */
    public Quote quote(
            String idempotencyKey,
            String categoryCode,
            String pickupStation,
            String returnStation,
            Instant pickupAt,
            Instant returnAt,
            LocalDate driverBirthDate,
            CoverageCode coverage,
            List<ExtraChoice> extras) {
        LocalDate pickupDay = LocalDate.ofInstant(pickupAt, clock.getZone());
        RentalRequest rental = new RentalRequest(categoryCode, pickupStation, returnStation, pickupAt, returnAt,
                pickupDay, DriverAgeBand.of(driverBirthDate, pickupDay), coverage, extras);
        try {
            return transaction.execute(status -> issueOnce(idempotencyKey, rental));
        } catch (IdempotencyKeyTakenException e) {
            return transaction.execute(status -> issueOnce(idempotencyKey, rental));
        }
    }

    /**
     * Reads a quote that can still be booked, with the values it was issued with.
     *
     * @param quoteId quote identifier
     * @return the quote
     * @throws QuoteNotFoundException if there is no quote with the identifier
     * @throws QuoteExpiredException  if the quote is older than its 15 minutes of validity
     */
    public Quote validQuote(UUID quoteId) {
        Quote quote = transaction.execute(status ->
                quotes.withId(quoteId).orElseThrow(() -> new QuoteNotFoundException(quoteId)));
        if (quote.isExpiredAt(clock.instant())) {
            throw new QuoteExpiredException(quoteId, quote.expiresAt());
        }
        return quote;
    }

    @Override
    public BookableQuote bookableQuote(UUID quoteId) {
        Quote quote = validQuote(quoteId);
        return new BookableQuote(quote.id(), quote.categoryCode(), quote.pickupStation(), quote.returnStation(),
                quote.pickupAt(), quote.returnAt(),
                quote.driverAgeBand() == DriverAgeBand.UNDER_25 ? AgeBand.UNDER_25 : AgeBand.STANDARD,
                quote.total().cents());
    }

    @Override
    public long oneDayCents(UUID quoteId) {
        return transaction.execute(status -> quotes.withId(quoteId)
                .orElseThrow(() -> new QuoteNotFoundException(quoteId))
                .oneDay()
                .cents());
    }

    @Override
    public Terms contractTerms(UUID quoteId) {
        ContractTerms terms = transaction.execute(status -> quotes.withId(quoteId)
                .orElseThrow(() -> new QuoteNotFoundException(quoteId))
                .contractTerms());
        return new Terms(
                terms.dailyRate().cents(),
                terms.extras().stream()
                        .map(extra -> new Extra(extra.code(), extra.pricePerDayCents(), extra.capCents(),
                                extra.quantity()))
                        .toList(),
                terms.coverage().name(),
                terms.excess().cents(),
                terms.deposit().cents(),
                terms.fuelPricePerLitre().cents(),
                terms.refuellingFee().cents());
    }

    private Quote issueOnce(String idempotencyKey, RentalRequest rental) {
        Optional<Quote> existing = Optional.ofNullable(idempotencyKey).flatMap(quotes::withIdempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        RateCard rateCard = rateCards.of(rental.categoryCode())
                .orElseThrow(() -> new NoRateForCategoryException(rental.categoryCode()));
        Coverage coverage = priceList.coverage(rental.coverage())
                .orElseThrow(() -> new UnknownCoverageException(rental.coverage().name()));
        boolean airport = airports.isAirport(rental.pickupStation()) || airports.isAirport(rental.returnStation());
        Prices prices = new Prices(rateCard, coverage, priceList.fees(), priceList.seasons(), priceList.extras(),
                fuel.current());
        Quote quote = Quote.issue(UUID.randomUUID(), idempotencyKey, rental, prices, airport, clock.instant());
        quotes.add(quote);
        return quote;
    }
}
