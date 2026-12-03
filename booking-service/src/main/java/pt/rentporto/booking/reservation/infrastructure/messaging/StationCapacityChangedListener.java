package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.StationCapacityChanged;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Anti-corruption layer for {@code StationCapacityChanged} of the fleet-service: translates the event into the
 * capacity read model of the reservation module. Each event is applied once, in the transaction that records it as
 * handled (ADR-07).
 */
@Component("reservationStationCapacityChangedListener")
class StationCapacityChangedListener {

    static final String QUEUE = "booking.reservation.station-capacity-changed";

    private final IdempotentConsumer consumer;
    private final FleetViews views;

    StationCapacityChangedListener(IdempotentConsumer consumer, FleetViews views) {
        this.consumer = consumer;
        this.views = views;
    }

    @RabbitListener(queues = QUEUE)
    void on(EventEnvelope<StationCapacityChanged> message) {
        consumer.process(QUEUE, message, changed -> views.capacityChanged(
                changed.stationCode(), changed.categoryCode(), changed.capacity(), message.occurredAt()));
    }
}
