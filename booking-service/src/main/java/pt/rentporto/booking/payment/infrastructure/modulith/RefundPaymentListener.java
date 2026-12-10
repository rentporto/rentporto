package pt.rentporto.booking.payment.infrastructure.modulith;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.payment.application.service.PaymentRefunds;

/**
 * Refunds a prepayment once the reservation that asks for it is committed (ADR-43). The event publication registry
 * keeps the request until the refund ends, and resubmits it if the service stops first, or if the provider did not
 * answer (ADR-31). The listener runs outside any transaction, so no database connection waits for the provider.
 */
@Component
class RefundPaymentListener {

    private final PaymentRefunds refunds;

    RefundPaymentListener(PaymentRefunds refunds) {
        this.refunds = refunds;
    }

    @Async
    @TransactionalEventListener
    void on(RefundPayment request) {
        refunds.refund(request);
    }
}
