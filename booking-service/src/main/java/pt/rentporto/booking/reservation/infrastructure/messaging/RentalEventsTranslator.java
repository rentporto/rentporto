package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.OpenOccupations;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.rental.VehicleReturned;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Consumes the returns the Rental publishes, so a one-way rental can stop occupying its pick-up station. The instant
 * of the event is the instant of the return.
 */
@Component
class RentalEventsTranslator {

    static final String VEHICLE_RETURNED = "booking.reservation.vehicle-returned";

    private final IdempotentConsumer consumer;
    private final OpenOccupations openOccupations;

    RentalEventsTranslator(IdempotentConsumer consumer, OpenOccupations openOccupations) {
        this.consumer = consumer;
        this.openOccupations = openOccupations;
    }

    @RabbitListener(queues = VEHICLE_RETURNED)
    void onVehicleReturned(EventEnvelope<VehicleReturned> message) {
        consumer.process(VEHICLE_RETURNED, message,
                returned -> openOccupations.vehicleReturned(returned.reservationId(), message.occurredAt()));
    }
}
