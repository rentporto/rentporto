package pt.rentporto.rental.infrastructure.client;

import feign.FeignException;
import java.util.UUID;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Component;
import pt.rentporto.rental.application.exception.FleetUnavailableException;
import pt.rentporto.rental.application.exception.NoVehicleAvailableException;
import pt.rentporto.rental.application.port.Fleet;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gets vehicles from the fleet-service with the token of the agent, behind a circuit breaker. The key of a rental is
 * always the same, so a pick-up tried again gets the vehicle already assigned.
 */
@Component
class FeignFleet implements Fleet {

    private static final int CONFLICT = 409;

    private final FleetClient client;
    private final CircuitBreakerFactory<?, ?> circuitBreakers;
    private final JsonMapper jsonMapper;

    FeignFleet(FleetClient client, CircuitBreakerFactory<?, ?> circuitBreakers, JsonMapper jsonMapper) {
        this.client = client;
        this.circuitBreakers = circuitBreakers;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public AssignedVehicle assign(UUID rentalId, String categoryCode, String station) {
        String authorization = CurrentAuthorization.header();
        FleetClient.AssignmentRequest request = new FleetClient.AssignmentRequest(rentalId, categoryCode, station);
        return circuitBreakers.create(ClientConfiguration.FLEET).run(
                () -> call(authorization, request),
                failure -> {
                    if (failure instanceof NoVehicleAvailableException none) {
                        throw none;
                    }
                    if (failure instanceof FeignException.FeignClientException rejected) {
                        throw rejected;
                    }
                    throw new FleetUnavailableException(rentalId);
                });
    }

    private AssignedVehicle call(String authorization, FleetClient.AssignmentRequest request) {
        try {
            FleetClient.Assignment assignment =
                    client.assign(authorization, "assignment-" + request.rentalId(), request);
            return new AssignedVehicle(assignment.licensePlate(), assignment.odometerKm());
        } catch (FeignException e) {
            if (e.status() == CONFLICT && "NO_VEHICLE_AVAILABLE".equals(code(e))) {
                throw new NoVehicleAvailableException(request.station(), request.categoryCode());
            }
            throw e;
        }
    }

    private String code(FeignException e) {
        return jsonMapper.readTree(e.contentUTF8()).path("code").asString();
    }
}
