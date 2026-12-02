package pt.rentporto.booking.pricing.domain.model;

/**
 * What a line of a quote charges, or discounts in the case of the duration discount.
 */
public enum PriceLineType {
    BASE_RATE,
    SEASON,
    DURATION_DISCOUNT,
    EXTRA,
    COVERAGE,
    AIRPORT_FEE,
    ONE_WAY_FEE,
    YOUNG_DRIVER_FEE
}
