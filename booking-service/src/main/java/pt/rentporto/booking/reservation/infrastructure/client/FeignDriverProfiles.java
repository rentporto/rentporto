package pt.rentporto.booking.reservation.infrastructure.client;

import feign.FeignException;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.exception.CustomersUnavailableException;
import pt.rentporto.booking.reservation.application.exception.DriverProfileMissingException;
import pt.rentporto.booking.reservation.application.port.DriverProfiles;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Asks the customer-service for the driver profile with the token of the customer, behind a circuit breaker. Without
 * an answer nothing is booked: a reservation is never made for a driver who was not checked.
 */
@Component
class FeignDriverProfiles implements DriverProfiles {

    private static final int NOT_FOUND = 404;

    private final CustomerClient client;
    private final CircuitBreakerFactory<?, ?> circuitBreakers;

    FeignDriverProfiles(CustomerClient client, CircuitBreakerFactory<?, ?> circuitBreakers) {
        this.client = client;
        this.circuitBreakers = circuitBreakers;
    }

    @Override
    public DriverProfile on(UUID customerId, LocalDate on) {
        String authorization = CurrentAuthorization.header();
        return circuitBreakers.create(ClientConfiguration.CUSTOMERS).run(
                () -> call(authorization, customerId, on),
                failure -> {
                    if (failure instanceof DriverProfileMissingException missing) {
                        throw missing;
                    }
                    throw new CustomersUnavailableException();
                });
    }

    private DriverProfile call(String authorization, UUID customerId, LocalDate on) {
        try {
            CustomerClient.Profile profile = client.driverProfile(authorization, customerId, on);
            return new DriverProfile(profile.age(), profile.licenseYears(), profile.licenseValid());
        } catch (FeignException e) {
            if (e.status() == NOT_FOUND) {
                throw new DriverProfileMissingException();
            }
            throw e;
        }
    }
}
