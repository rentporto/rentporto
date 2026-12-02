package pt.rentporto.booking.pricing.domain.model;

/**
 * What a line of a quote charges or discounts.
 */
public enum QuoteLineType {
    BASE_RATE,
    SEASON,
    DURATION_DISCOUNT,
    EXTRA,
    COVERAGE,
    AIRPORT_FEE,
    ONE_WAY_FEE,
    YOUNG_DRIVER_FEE
}
