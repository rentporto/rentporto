package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.OneWayOccupations;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.rental.VehicleReturned;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Anti-corruption layer for {@code VehicleReturned} of the rental-service: only the reservation and the instant of the
 * return matter to the one-way rule (ADR-35). Each event is applied once, in the transaction that records it as
 * handled (ADR-07).
 */
@Component("reservationVehicleReturnedListener")
class VehicleReturnedListener {

    static final String QUEUE = "booking.reservation.vehicle-returned";

    private final IdempotentConsumer consumer;
    private final OneWayOccupations occupations;

    VehicleReturnedListener(IdempotentConsumer consumer, OneWayOccupations occupations) {
        this.consumer = consumer;
        this.occupations = occupations;
    }

    @RabbitListener(queues = QUEUE)
    void on(EventEnvelope<VehicleReturned> message) {
        consumer.process(QUEUE, message,
                returned -> occupations.vehicleReturned(returned.reservationId(), message.occurredAt()));
    }
}
