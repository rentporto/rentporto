package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Anti-corruption layer for {@code VehicleCategoryChanged} of the fleet-service: translates the event into the
 * category read model of the reservation module. Each event is applied once, in the transaction that records it as
 * handled (ADR-07).
 */
@Component("reservationVehicleCategoryChangedListener")
class VehicleCategoryChangedListener {

    static final String QUEUE = "booking.reservation.vehicle-category-changed";

    private final IdempotentConsumer consumer;
    private final FleetViews views;

    VehicleCategoryChangedListener(IdempotentConsumer consumer, FleetViews views) {
        this.consumer = consumer;
        this.views = views;
    }

    @RabbitListener(queues = QUEUE)
    void on(EventEnvelope<VehicleCategoryChanged> message) {
        consumer.process(QUEUE, message, changed -> views.categoryChanged(changed.categoryCode(), changed.name(),
                changed.minimumAge(), changed.minimumLicenseYears(), message.occurredAt()));
    }
}
