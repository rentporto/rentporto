package pt.rentporto.booking.reservation.domain.model;

/**
 * Availability of a category for a period: the lowest across the days the period occupies.
 *
 * @param categoryCode ACRISS code of the category
 * @param categoryName name of the category
 * @param available    vehicles that can still be promised on every one of the days
 */
public record Availability(String categoryCode, String categoryName, int available) {
}
