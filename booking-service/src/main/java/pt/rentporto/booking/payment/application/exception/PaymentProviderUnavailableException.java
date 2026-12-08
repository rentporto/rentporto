package pt.rentporto.booking.payment.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The payment provider did not answer in time; the operation can be tried again (503).
 */
public class PaymentProviderUnavailableException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param operation operation that got no answer, e.g. {@code charge}
     */
    public PaymentProviderUnavailableException(String operation) {
        super("PROVIDER_UNAVAILABLE", Category.UNAVAILABLE,
                "The payment provider did not answer the " + operation + " in time; try again later");
    }
}
