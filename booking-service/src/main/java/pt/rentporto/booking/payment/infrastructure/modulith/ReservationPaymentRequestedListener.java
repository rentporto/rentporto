package pt.rentporto.booking.payment.infrastructure.modulith;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import pt.rentporto.booking.payment.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.payment.application.service.PrepaymentCharging;

/**
 * Charges a reservation once it is committed (ADR-06, ADR-42). The event publication registry keeps the request
 * until the charge ends, and resubmits it if the service stops first (ADR-31). The listener runs outside any
 * transaction, so no database connection waits for the provider. Charging can be switched off with
 * {@code rentporto.payment.charge-reservations=false}; the reservations then stay waiting for their payment.
 */
@Component
@ConditionalOnProperty(name = "rentporto.payment.charge-reservations", havingValue = "true", matchIfMissing = true)
class ReservationPaymentRequestedListener {

    private final PrepaymentCharging charging;

    ReservationPaymentRequestedListener(PrepaymentCharging charging) {
        this.charging = charging;
    }

    @Async
    @TransactionalEventListener
    void on(ReservationPaymentRequested request) {
        charging.charge(request);
    }
}
