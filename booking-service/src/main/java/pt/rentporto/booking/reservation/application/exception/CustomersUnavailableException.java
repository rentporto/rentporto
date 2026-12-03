package pt.rentporto.booking.reservation.application.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * The customer-service did not answer in time, or its circuit breaker is open (503): nothing is booked.
 */
public class CustomersUnavailableException extends BusinessException {

    /**
     * Creates the exception.
     */
    public CustomersUnavailableException() {
        super("CUSTOMERS_UNAVAILABLE", Category.UNAVAILABLE, "The driver cannot be checked now; try again later");
    }
}
