package pt.rentporto.booking.reservation.domain.model;

/**
 * The driver on the day of the pick-up, as the customer-service computes it from the profile of the customer.
 *
 * @param age          age in full years
 * @param licenseYears full years since the driving licence was issued
 * @param licenseValid whether the licence was already issued and had not expired
 */
public record DriverProfile(int age, int licenseYears, boolean licenseValid) {

    private static final int YOUNG_DRIVER_AGE = 25;

    /**
     * Tells whether the driver pays the young driver fee.
     *
     * @return {@code true} if the driver is under 25
     */
    public boolean isYoungDriver() {
        return age < YOUNG_DRIVER_AGE;
    }
}
