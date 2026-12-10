package pt.rentporto.booking.payment.api.controller;

import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.payment.api.contract.ReceiptsApi;
import pt.rentporto.booking.payment.api.model.PaymentType;
import pt.rentporto.booking.payment.api.model.ReceiptLine;
import pt.rentporto.booking.payment.api.response.ReceiptResponse;
import pt.rentporto.booking.payment.application.model.Receipt;
import pt.rentporto.booking.payment.application.service.PaymentQueries;
import pt.rentporto.events.Money;
import pt.rentporto.web.security.AuthenticatedUser;

@RestController
class ReceiptsController implements ReceiptsApi {

    private final PaymentQueries queries;

    ReceiptsController(PaymentQueries queries) {
        this.queries = queries;
    }

    @Override
    @PreAuthorize("hasRole('CUSTOMER')")
    public ReceiptResponse receipt(UUID id) {
        Receipt receipt = queries.receipt(id, AuthenticatedUser.id());
        return new ReceiptResponse(receipt.reservationId(), receipt.reservationId(),
                receipt.lines().stream()
                        .map(line -> new ReceiptLine(PaymentType.valueOf(line.type().name()), line.description(),
                                Money.ofCents(line.amountCents())))
                        .toList(),
                Money.ofCents(receipt.vatCents()), Money.ofCents(receipt.totalCents()),
                receipt.issuedAt().atOffset(ZoneOffset.UTC));
    }
}
