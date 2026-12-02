package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A season ends before it starts or has a multiplier that is not positive (422).
 */
public class InvalidSeasonException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param detail what is wrong
     */
    public InvalidSeasonException(String detail) {
        super("INVALID_SEASON", Category.UNPROCESSABLE, detail);
    }
}
