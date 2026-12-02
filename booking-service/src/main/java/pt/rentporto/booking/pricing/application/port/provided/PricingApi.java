package pt.rentporto.booking.pricing.application.port.provided;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Pricing as seen by the other modules: they read a quote that is still valid, never the price list, and never price
 * again (ADR-32).
 */
public interface PricingApi {

    /**
     * Reads a quote that can still be booked.
     *
     * @param quoteId identifier of the quote
     * @return the quote
     * @throws pt.rentporto.booking.pricing.domain.exception.QuoteNotFoundException if there is no such quote
     * @throws pt.rentporto.booking.pricing.domain.exception.QuoteExpiredException  if its 15 minutes have passed
     */
    PricedQuote validQuote(UUID quoteId);

    /**
     * Quote as the other modules see it; amounts in cents.
     *
     * @param quoteId       identifier
     * @param categoryCode  ACRISS code of the category
     * @param pickupStation code of the pick-up station
     * @param returnStation code of the return station
     * @param pickupAt      pick-up
     * @param returnAt      return
     * @param driverAgeBand {@code UNDER_25} or {@code STANDARD}
     * @param totalCents    amount to prepay, VAT included
     * @param terms         terms frozen in the quote
     */
    record PricedQuote(
            UUID quoteId,
            String categoryCode,
            String pickupStation,
            String returnStation,
            Instant pickupAt,
            Instant returnAt,
            String driverAgeBand,
            long totalCents,
            Terms terms) {
    }

    /**
     * Contract terms of a quote, in cents (ADR-09).
     *
     * @param dailyRateCents         base daily rate
     * @param extras                 extras chosen
     * @param coverage               coverage code
     * @param excessCents            maximum the customer pays for damages
     * @param depositCents           amount held at pick-up
     * @param fuelPricePerLitreCents price of each litre missing at the return
     * @param refuellingFeeCents     service fee when fuel is missing
     */
    record Terms(
            long dailyRateCents,
            List<TermsExtra> extras,
            String coverage,
            long excessCents,
            long depositCents,
            long fuelPricePerLitreCents,
            long refuellingFeeCents) {
    }

    /**
     * Extra agreed in a quote, for all its units.
     *
     * @param code             code of the extra
     * @param pricePerDayCents price per day
     * @param capCents         maximum for the whole rental
     */
    record TermsExtra(String code, long pricePerDayCents, long capCents) {
    }
}
