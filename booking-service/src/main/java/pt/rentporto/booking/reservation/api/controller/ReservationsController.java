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
import pt.rentporto.booking.reservation.api.model.ReservationMapping;
import pt.rentporto.booking.reservation.api.request.CancellationRequest;
import pt.rentporto.booking.reservation.api.request.CreateReservationRequest;
import pt.rentporto.booking.reservation.api.response.ReservationResponse;
import pt.rentporto.booking.reservation.application.service.ReservationQueries;
import pt.rentporto.booking.reservation.application.service.ReservationSaga;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.web.error.EndpointNotImplementedException;
import pt.rentporto.web.security.AuthenticatedUser;

@RestController
class ReservationsController implements ReservationsApi {

    private final ReservationSaga saga;
    private final ReservationQueries queries;

    ReservationsController(ReservationSaga saga, ReservationQueries queries) {
        this.saga = saga;
        this.queries = queries;
    }

    @Override
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ReservationResponse> createReservation(
            String idempotencyKey, CreateReservationRequest request) {
        Reservation reservation = saga.create(
                AuthenticatedUser.id(), request.quoteId(), request.paymentMethodId(), idempotencyKey);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/reservations/{id}").buildAndExpand(reservation.id()).toUri();
        return ResponseEntity.accepted().location(location).body(ReservationMapping.response(reservation));
    }

    @Override
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
    public ReservationResponse reservation(UUID id) {
        Reservation reservation = AuthenticatedUser.hasRole("AGENT")
                ? queries.reservation(id)
                : queries.reservationOf(id, AuthenticatedUser.id());
        return ReservationMapping.response(reservation);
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
