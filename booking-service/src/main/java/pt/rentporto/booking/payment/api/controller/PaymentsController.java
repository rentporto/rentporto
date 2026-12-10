package pt.rentporto.booking.payment.api.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.payment.api.contract.PaymentsApi;
import pt.rentporto.booking.payment.api.model.PaymentStatus;
import pt.rentporto.booking.payment.api.model.PaymentType;
import pt.rentporto.booking.payment.api.response.PaymentResponse;
import pt.rentporto.booking.payment.application.service.PaymentQueries;
import pt.rentporto.events.Money;
import pt.rentporto.web.security.AuthenticatedUser;

@RestController
class PaymentsController implements PaymentsApi {

    private final PaymentQueries queries;

    PaymentsController(PaymentQueries queries) {
        this.queries = queries;
    }

    @Override
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT', 'ADMIN')")
    public List<PaymentResponse> payments(UUID reservationId) {
        boolean staff = AuthenticatedUser.hasRole("AGENT") || AuthenticatedUser.hasRole("ADMIN");
        return queries.ofReservation(reservationId, staff ? null : AuthenticatedUser.id()).stream()
                .map(payment -> new PaymentResponse(payment.id(), payment.reservationId(),
                        PaymentType.valueOf(payment.type().name()), PaymentStatus.valueOf(payment.status().name()),
                        Money.ofCents(payment.amountCents())))
                .toList();
    }
}
