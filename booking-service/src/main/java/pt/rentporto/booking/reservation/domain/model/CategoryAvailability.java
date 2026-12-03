package pt.rentporto.booking.reservation.domain.model;

/**
 * Vehicles of a category that can still be booked at a station for the whole of a period.
 *
 * @param category  the category
 * @param available vehicles free on every day of the period; zero if the category is unavailable
 */
public record CategoryAvailability(CategoryView category, int available) {

    public boolean isAvailable() {
        return available > 0;
    }
}
