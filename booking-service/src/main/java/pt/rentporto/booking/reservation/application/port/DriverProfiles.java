package pt.rentporto.booking.reservation.application.port;

import java.time.LocalDate;
import java.util.UUID;
import pt.rentporto.booking.reservation.application.exception.CustomersUnavailableException;
import pt.rentporto.booking.reservation.application.exception.DriverProfileMissingException;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Driver profiles of the Customers context.
 */
public interface DriverProfiles {

    /**
     * Age and licence of a customer on a date, asked with the token of the request being served.
     *
     * @param customerId customer
     * @param on         the pick-up date
     * @return the profile
     * @throws CustomersUnavailableException  if the customer-service does not answer in time
     * @throws DriverProfileMissingException if the customer has no profile
     */
    DriverProfile on(UUID customerId, LocalDate on);
}
