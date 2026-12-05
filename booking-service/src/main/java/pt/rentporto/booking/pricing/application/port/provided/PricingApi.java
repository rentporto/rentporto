package pt.rentporto.booking.pricing.application.port.provided;

import java.time.Instant;
import java.util.List;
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
     * Contract terms frozen in a quote, also once it has expired: a booked quote keeps them for the reservation
     * (ADR-09, ADR-32).
     *
     * @param quoteId quote identifier
     * @return the terms
     * @throws pt.rentporto.web.error.BusinessException {@code QUOTE_NOT_FOUND} if there is no such quote
     */
    Terms contractTerms(UUID quoteId);

    /**
     * Price of one day of a quote, also once it has expired: its total divided by its days, rounded to the cent. A
     * cancellation less than 48 hours before the pick-up keeps it (ADR-14, ADR-38).
     *
     * @param quoteId quote identifier
     * @return the price of one day, in cents
     * @throws pt.rentporto.web.error.BusinessException {@code QUOTE_NOT_FOUND} if there is no such quote
     */
    long oneDayCents(UUID quoteId);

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
     * Conditions of the rental frozen in a quote.
     *
     * @param dailyRateCents         base daily rate of the category, in cents
     * @param extras                 extras chosen
     * @param coverage               code of the coverage chosen, e.g. {@code MEDIUM}
     * @param excessCents            maximum the customer pays for damages, in cents
     * @param depositCents           security deposit held at pick-up, in cents
     * @param fuelPricePerLitreCents price per missing litre of fuel, in cents
     * @param refuellingFeeCents     fee for a vehicle returned with less fuel, in cents
     */
    record Terms(
            long dailyRateCents,
            List<Extra> extras,
            String coverage,
            long excessCents,
            long depositCents,
            long fuelPricePerLitreCents,
            long refuellingFeeCents) {

        public Terms {
            extras = List.copyOf(extras);
        }
    }

    /**
     * An extra chosen, at the price of the quote.
     *
     * @param code             extra code, e.g. {@code CHILD_SEAT}
     * @param pricePerDayCents price per day of one unit, in cents
     * @param capCents         most charged for one unit over the rental, in cents
     * @param quantity         units chosen
     */
    record Extra(String code, long pricePerDayCents, long capCents, int quantity) {
    }

    /**
     * Age band of the driver on the day of the pick-up: under 25 pays the young driver fee.
     */
    enum AgeBand {
        UNDER_25,
        STANDARD
    }
}
