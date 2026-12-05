package pt.rentporto.booking.reservation.api.controller;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.rentporto.booking.reservation.api.contract.ReservationsApi;
import pt.rentporto.booking.reservation.api.request.CancellationRequest;
import pt.rentporto.booking.reservation.api.request.CreateReservationRequest;
import pt.rentporto.booking.reservation.api.response.ReservationResponse;
import pt.rentporto.booking.reservation.application.service.ReservationBooking;
import pt.rentporto.booking.reservation.application.service.ReservationQueries;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.web.error.EndpointNotImplementedException;
import pt.rentporto.web.security.AuthenticatedUser;

@RestController
class ReservationsController implements ReservationsApi {

    private final ReservationBooking booking;
    private final ReservationQueries queries;

    ReservationsController(ReservationBooking booking, ReservationQueries queries) {
        this.booking = booking;
        this.queries = queries;
    }

    @Override
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ReservationResponse> createReservation(
            String idempotencyKey, CreateReservationRequest request) {
        Reservation reservation =
                booking.book(AuthenticatedUser.id(), idempotencyKey, request.quoteId(), request.paymentMethodId());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/reservations/{id}")
                .buildAndExpand(reservation.id())
                .toUri();
        return ResponseEntity.accepted().location(location).body(ReservationResponse.from(reservation));
    }

    @Override
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
    public ReservationResponse reservation(UUID id) {
        UUID customer = AuthenticatedUser.hasRole("AGENT") ? null : AuthenticatedUser.id();
        return ReservationResponse.from(queries.reservation(id, customer));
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
