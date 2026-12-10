package pt.rentporto.booking.payment.api.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.payment.api.contract.DepositsApi;
import pt.rentporto.booking.payment.api.model.DepositStatus;
import pt.rentporto.booking.payment.api.request.DepositRequest;
import pt.rentporto.booking.payment.api.response.DepositResponse;
import pt.rentporto.booking.payment.application.service.DepositHolds;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.events.Money;

@RestController
class DepositsController implements DepositsApi {

    private final DepositHolds deposits;

    DepositsController(DepositHolds deposits) {
        this.deposits = deposits;
    }

    @Override
    @PreAuthorize("hasRole('AGENT')")
    public DepositResponse authorizeDeposit(String idempotencyKey, DepositRequest request) {
        Payment deposit = deposits.hold(
                request.rentalId(), request.reservationId(), request.amount().amountCents(), idempotencyKey);
        return new DepositResponse(deposit.id(), DepositStatus.AUTHORIZED, Money.ofCents(deposit.amountCents()));
    }
}
