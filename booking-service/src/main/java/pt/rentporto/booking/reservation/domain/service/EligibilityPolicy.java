package pt.rentporto.booking.reservation.domain.service;

import pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Who may drive a category, on the day of the pick-up: a valid licence, at least 21 years of age and 2 years of
 * licence, or more if the category asks for it, as the Fleet publishes it (25 years for the Premium categories).
 */
public final class EligibilityPolicy {

    /** Minimum age of any driver. */
    static final int MINIMUM_AGE = 21;

    /** Minimum years since the licence was issued, for any driver. */
    static final int MINIMUM_LICENSE_YEARS = 2;

    private EligibilityPolicy() {
    }

    /**
     * Checks that a driver may drive a category.
     *
     * @param driver   the driver on the day of the pick-up
     * @param category the category booked
     * @throws DriverNotEligibleException if the driver does not meet the requirements
     */
    public static void check(DriverProfile driver, CategoryView category) {
        int minimumAge = Math.max(MINIMUM_AGE, category.minimumAge());
        int minimumLicenseYears = Math.max(MINIMUM_LICENSE_YEARS, category.minimumLicenseYears());
        if (!driver.licenseValid()) {
            throw new DriverNotEligibleException(category.code(), "the driving licence is not valid");
        }
        if (driver.age() < minimumAge) {
            throw new DriverNotEligibleException(category.code(), "the driver must be at least " + minimumAge);
        }
        if (driver.licenseYears() < minimumLicenseYears) {
            throw new DriverNotEligibleException(category.code(),
                    "the licence must have been held for at least " + minimumLicenseYears + " years");
        }
    }
}
