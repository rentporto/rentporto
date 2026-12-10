package pt.rentporto.booking.payment.infrastructure.modulith;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.rentporto.booking.payment.application.model.DepositSettlementRequested;
import pt.rentporto.booking.payment.application.service.DepositSettlements;

/**
 * Settles a deposit once the message that asks for it is recorded as handled (ADR-45). The event publication
 * registry keeps the request until the settlement ends, and resubmits it if the service stops first, or if the
 * provider did not answer (ADR-31). The listener runs outside any transaction, so no database connection waits for
 * the provider.
 */
@Component
class DepositSettlementRequestedListener {

    private final DepositSettlements settlements;

    DepositSettlementRequestedListener(DepositSettlements settlements) {
        this.settlements = settlements;
    }

    @Async
    @TransactionalEventListener
    void on(DepositSettlementRequested request) {
        settlements.settle(request);
    }
}
