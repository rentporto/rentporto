package pt.rentporto.booking.reservation.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.reservation.api.contract.AvailabilityApi;
import pt.rentporto.booking.reservation.api.response.AvailabilityResponse;
import pt.rentporto.booking.reservation.application.service.AvailabilityQueries;

@RestController
class AvailabilityController implements AvailabilityApi {

    private final AvailabilityQueries queries;

    AvailabilityController(AvailabilityQueries queries) {
        this.queries = queries;
    }

    @Override
    @PreAuthorize("permitAll()")
    public List<AvailabilityResponse> availability(
            String pickupStation, String returnStation, OffsetDateTime from, OffsetDateTime to) {
        return queries.availability(pickupStation, returnStation, from.toInstant(), to.toInstant()).stream()
                .map(AvailabilityResponse::from)
                .toList();
    }
}
