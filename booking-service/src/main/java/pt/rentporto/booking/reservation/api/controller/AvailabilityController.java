package pt.rentporto.booking.reservation.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.reservation.api.contract.AvailabilityApi;
import pt.rentporto.booking.reservation.api.response.AvailabilityResponse;
import pt.rentporto.booking.reservation.application.service.AvailabilityQueries;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;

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
        RentalPeriod period = new RentalPeriod(from.toInstant(), to.toInstant());
        return queries.availability(pickupStation, returnStation, period).stream()
                .map(availability -> new AvailabilityResponse(
                        availability.categoryCode(), availability.categoryName(), availability.available()))
                .toList();
    }
}
