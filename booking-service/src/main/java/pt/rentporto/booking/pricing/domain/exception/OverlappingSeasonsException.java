package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * Two seasons share a day, so the multiplier of that day would be ambiguous (422).
 */
public class OverlappingSeasonsException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param first  name of one season
     * @param second name of the other
     */
    public OverlappingSeasonsException(String first, String second) {
        super("OVERLAPPING_SEASONS", Category.UNPROCESSABLE, "The seasons " + first + " and " + second + " overlap");
    }
}
