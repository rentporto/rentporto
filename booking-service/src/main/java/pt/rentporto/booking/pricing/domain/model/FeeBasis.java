package pt.rentporto.booking.pricing.domain.model;

/**
 * How often a fee is charged.
 */
public enum FeeBasis {
    /** For every day of the rental. */
    DAY,
    /** Once per rental. */
    RENTAL
}
