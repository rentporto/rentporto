package pt.rentporto.booking.reservation.infrastructure.modulith;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.payment.application.model.event.PaymentCompleted;
import pt.rentporto.booking.payment.application.model.event.PaymentFailed;
import pt.rentporto.booking.reservation.application.service.ReservationSaga;

/**
 * Receives the outcome of the prepayment from the payment module, after the commit of its transaction. Spring
 * Modulith marks the publication completed only when the saga applied it, and resubmits it otherwise (ADR-31).
 */
@Component
class PaymentEventsListener {

    private final ReservationSaga saga;

    PaymentEventsListener(ReservationSaga saga) {
        this.saga = saga;
    }

    @ApplicationModuleListener
    void on(PaymentCompleted completed) {
        saga.paymentCompleted(completed.reservationId(), completed.paymentId());
    }

    @ApplicationModuleListener
    void on(PaymentFailed failed) {
        saga.paymentFailed(failed.reservationId());
    }
}
