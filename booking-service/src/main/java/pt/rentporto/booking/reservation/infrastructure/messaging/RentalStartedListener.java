package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.ReservationPickUps;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.rental.RentalStarted;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Anti-corruption layer for {@code RentalStarted} of the rental-service: only the reservation and the instant of the
 * pick-up matter to the reservation (ADR-39). Each event is applied once, in the transaction that records it as
 * handled (ADR-07).
 */
@Component("reservationRentalStartedListener")
class RentalStartedListener {

    static final String QUEUE = "booking.reservation.rental-started";

    private final IdempotentConsumer consumer;
    private final ReservationPickUps pickUps;

    RentalStartedListener(IdempotentConsumer consumer, ReservationPickUps pickUps) {
        this.consumer = consumer;
        this.pickUps = pickUps;
    }

    @RabbitListener(queues = QUEUE)
    void on(EventEnvelope<RentalStarted> message) {
        consumer.process(QUEUE, message,
                started -> pickUps.pickedUp(started.reservationId(), started.pickedUpAt().toInstant()));
    }
}
