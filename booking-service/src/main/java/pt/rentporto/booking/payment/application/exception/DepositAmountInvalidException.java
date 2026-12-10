package pt.rentporto.booking.payment.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The deposit asked is not a positive amount (422).
 */
public class DepositAmountInvalidException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param amountCents amount asked, in cents
     */
    public DepositAmountInvalidException(long amountCents) {
        super("DEPOSIT_AMOUNT_INVALID", Category.UNPROCESSABLE,
                "The deposit must be a positive amount, was " + amountCents + " cents");
    }
}
