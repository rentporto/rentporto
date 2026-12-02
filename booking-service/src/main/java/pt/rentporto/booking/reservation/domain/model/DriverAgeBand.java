package pt.rentporto.booking.reservation.domain.model;

/**
 * Age band of the driver on the pick-up date; it decides the young driver fee and is frozen in the quote.
 */
public enum DriverAgeBand {
    /** Under 25: pays the young driver fee. */
    UNDER_25,
    /** 25 or older. */
    STANDARD;

    /**
     * The band of an age.
     *
     * @param age age in full years
     * @return the band
     */
    public static DriverAgeBand of(int age) {
        return age < 25 ? UNDER_25 : STANDARD;
    }
}
