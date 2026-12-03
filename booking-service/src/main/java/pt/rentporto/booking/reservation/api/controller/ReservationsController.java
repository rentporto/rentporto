package pt.rentporto.booking.reservation.api.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.reservation.api.contract.ReservationsApi;
import pt.rentporto.booking.reservation.api.request.CancellationRequest;
import pt.rentporto.booking.reservation.api.request.CreateReservationRequest;
import pt.rentporto.booking.reservation.api.response.ReservationResponse;
import pt.rentporto.booking.reservation.application.service.DriverEligibility;
import pt.rentporto.web.error.EndpointNotImplementedException;
import pt.rentporto.web.security.AuthenticatedUser;

@RestController
class ReservationsController implements ReservationsApi {

    private final DriverEligibility eligibility;

    ReservationsController(DriverEligibility eligibility) {
        this.eligibility = eligibility;
    }

    @Override
    @PreAuthorize("hasRole('CUSTOMER')")
    public ReservationResponse createReservation(String idempotencyKey, CreateReservationRequest request) {
        eligibility.check(AuthenticatedUser.id(), request.quoteId());
        // The reservation itself (capacity, payment and saga) comes in RP-28.
        throw new EndpointNotImplementedException();
    }

    @Override
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
    public ReservationResponse reservation(UUID id) {
        throw new EndpointNotImplementedException();
    }

    @Override
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<ReservationResponse> myReservations() {
        throw new EndpointNotImplementedException();
    }

    @Override
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
    public ReservationResponse cancel(UUID id, CancellationRequest request) {
        throw new EndpointNotImplementedException();
    }

    @Override
    @PreAuthorize("hasRole('AGENT')")
    public List<ReservationResponse> pickUpsOfTheDay(String station, LocalDate date) {
        throw new EndpointNotImplementedException();
    }
}
