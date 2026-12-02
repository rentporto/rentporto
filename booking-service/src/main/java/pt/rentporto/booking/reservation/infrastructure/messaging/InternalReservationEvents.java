package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.reservation.domain.model.Reservation;

/**
 * Publishes the events of the saga inside the booking-service; Spring Modulith keeps them in the publication registry
 * until their listener completes (ADR-31).
 */
@Component
class InternalReservationEvents implements ReservationEvents {

    private final ApplicationEventPublisher events;

    InternalReservationEvents(ApplicationEventPublisher events) {
        this.events = events;
    }

    @Override
    public void paymentRequested(Reservation reservation, String paymentMethodId) {
        events.publishEvent(new ReservationPaymentRequested(
                reservation.id(), reservation.customerId(), reservation.total().cents(), paymentMethodId));
    }
}
