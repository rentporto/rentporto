package pt.rentporto.booking.payment.application.exception;

import java.util.UUID;
import pt.rentporto.web.error.BusinessException;

/**
 * The reservation has no receipt: nothing was charged for it (404).
 */
public class ReceiptNotFoundException extends BusinessException {

    /**
     * Creates the exception.
     *
     * @param receiptId receipt identifier, the reservation
     */
    public ReceiptNotFoundException(UUID receiptId) {
        super("RECEIPT_NOT_FOUND", Category.NOT_FOUND, "There is no receipt " + receiptId);
    }
}
