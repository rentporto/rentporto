package pt.rentporto.booking.reservation.application.port;

import java.time.LocalDate;
import java.util.UUID;
import pt.rentporto.booking.reservation.application.exception.CustomersUnavailableException;
import pt.rentporto.booking.reservation.application.exception.DriverProfileMissingException;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Driver profiles of the customer-service. Implemented in the infrastructure.
 */
public interface DriverProfiles {

    /**
     * The driver profile of a customer on a day.
     *
     * @param customerId customer identifier
     * @param day        day of the pick-up
     * @return the profile
     * @throws DriverProfileMissingException if the customer has no driver profile
     * @throws CustomersUnavailableException if the customer-service does not answer in time
     */
    DriverProfile on(UUID customerId, LocalDate day);
}
