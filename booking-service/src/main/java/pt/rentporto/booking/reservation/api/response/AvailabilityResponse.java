package pt.rentporto.booking.reservation.api.response;

import pt.rentporto.booking.reservation.domain.model.CategoryAvailability;

/**
 * Vehicles of a category still available for a period.
 *
 * @param categoryCode ACRISS code of the category
 * @param categoryName name of the category, e.g. {@code Group B - Economy}
 * @param available    vehicles that can still be booked on every day of the period; zero if unavailable
 */
public record AvailabilityResponse(String categoryCode, String categoryName, int available) {

    public static AvailabilityResponse from(CategoryAvailability availability) {
        return new AvailabilityResponse(availability.category().code(), availability.category().name(),
                availability.available());
    }
}
