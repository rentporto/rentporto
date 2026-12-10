package pt.rentporto.booking.payment.api.contract;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import pt.rentporto.booking.payment.api.response.ReceiptResponse;

/**
 * Receipts.
 */
@Tag(name = "Receipts")
public interface ReceiptsApi {

    /**
     * Reads the receipt of a reservation: the prepayment, the charges at the return and the refunds, itemised. Its
     * identifier is the reservation. Business errors: {@code RECEIPT_NOT_FOUND}, {@code RESERVATION_NOT_OWNED}. Roles:
     * CUSTOMER (owner).
     *
     * @param id receipt identifier, the reservation
     * @return the receipt
     */
    @GetMapping("/receipts/{id}")
    ReceiptResponse receipt(@PathVariable UUID id);
}
