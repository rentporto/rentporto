package pt.rentporto.booking.pricing.domain.model;

import java.time.LocalDate;
import java.time.Period;

/**
 * Age band of the driver on the day of the pick-up; it decides the young driver fee.
 */
public enum DriverAgeBand {
    UNDER_25,
    STANDARD;

    private static final int YOUNG_DRIVER_AGE = 25;

    /**
     * Band of a driver on a day.
     *
     * @param birthDate date of birth of the driver
     * @param on        day of the pick-up
     * @return the band
     */
    public static DriverAgeBand of(LocalDate birthDate, LocalDate on) {
        return Period.between(birthDate, on).getYears() < YOUNG_DRIVER_AGE ? UNDER_25 : STANDARD;
    }
}
