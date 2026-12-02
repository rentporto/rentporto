package pt.rentporto.booking.reservation.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The customer-service did not answer within 2 s, so the driver cannot be checked and nothing is booked.
 */
public class CustomersUnavailableException extends BusinessException {

    public CustomersUnavailableException() {
        super("CUSTOMERS_UNAVAILABLE", Category.UNAVAILABLE,
                "The driver cannot be checked right now; try again in a moment");
    }
}
