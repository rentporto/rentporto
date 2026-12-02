package pt.rentporto.booking.reservation.domain.service;

import java.util.UUID;
import pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException;
import pt.rentporto.booking.reservation.domain.exception.QuoteDriverMismatchException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverAgeBand;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Eligibility: the driver meets, on the pick-up date, the minimum age and years of licence of the category, with a
 * valid licence. Every category asks for at least 21 years of age and 2 of licence; the Premium ones ask for 25 years.
 * The quote must have been priced for the real age band of the driver, because the young driver fee depends on it.
 */
public final class EligibilityPolicy {

    /** Minimum age of any driver. */
    public static final int MINIMUM_AGE = 21;

    /** Minimum years of licence of any driver. */
    public static final int MINIMUM_LICENSE_YEARS = 2;

    private EligibilityPolicy() {
    }

    /**
     * Checks a driver for a category and the age band of a quote.
     *
     * @param category   category booked
     * @param driver     driver on the pick-up date
     * @param quoteId    quote booked
     * @param quotedBand age band the quote was priced for
     * @throws DriverNotEligibleException   if the driver cannot drive the category
     * @throws QuoteDriverMismatchException if the quote was priced for another age band
     */
    public static void check(CategoryView category, DriverProfile driver, UUID quoteId, DriverAgeBand quotedBand) {
        if (!driver.licenseValid()
                || driver.age() < Math.max(MINIMUM_AGE, category.minimumAge())
                || driver.licenseYears() < Math.max(MINIMUM_LICENSE_YEARS, category.minimumLicenseYears())) {
            throw new DriverNotEligibleException(category.categoryCode());
        }
        if (DriverAgeBand.of(driver.age()) != quotedBand) {
            throw new QuoteDriverMismatchException(quoteId);
        }
    }
}
