package pt.rentporto.booking.pricing.application.port.provided;

import java.time.Instant;
import java.util.UUID;

/**
 * Quotes as the other modules see them. Implemented by the pricing module.
 */
public interface PricingApi {

    /**
     * A quote that can still be booked.
     *
     * @param quoteId quote identifier
     * @return what the quote was issued for
     * @throws pt.rentporto.web.error.BusinessException {@code QUOTE_NOT_FOUND} if there is no such quote, or
     *                                                  {@code QUOTE_EXPIRED} if it can no longer be booked
     */
    BookableQuote bookableQuote(UUID quoteId);

    /**
     * What a quote was issued for.
     *
     * @param quoteId       quote identifier
     * @param categoryCode  ACRISS code of the category
     * @param pickupStation code of the pick-up station
     * @param returnStation code of the return station
     * @param pickupAt      pick-up instant
     * @param returnAt      return instant
     * @param driverAgeBand age band of the driver the quote was priced for
     * @param totalCents    total to pay in advance, VAT included, in cents
     */
    record BookableQuote(
            UUID quoteId,
            String categoryCode,
            String pickupStation,
            String returnStation,
            Instant pickupAt,
            Instant returnAt,
            AgeBand driverAgeBand,
            long totalCents) {
    }

    /**
     * Age band of the driver on the day of the pick-up: under 25 pays the young driver fee.
     */
    enum AgeBand {
        UNDER_25,
        STANDARD
    }
}
