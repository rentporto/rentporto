package pt.rentporto.booking.reservation.domain.model;

/**
 * Age and licence of a customer on the pick-up date, as the Customers context computes them.
 *
 * @param age          age in full years
 * @param licenseYears full years since the licence was issued
 * @param licenseValid whether the licence was issued and had not expired on that date
 */
public record DriverProfile(int age, int licenseYears, boolean licenseValid) {
}
