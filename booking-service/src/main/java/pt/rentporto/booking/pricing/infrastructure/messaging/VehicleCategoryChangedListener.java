package pt.rentporto.booking.pricing.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Consumes {@code VehicleCategoryChanged} from the fleet-service, so that pricing knows which categories can have a
 * rate. Each event is applied once, in the transaction that records it as handled (ADR-07).
 */
@Component
class VehicleCategoryChangedListener {

    static final String QUEUE = "booking.pricing.vehicle-category-changed";

    private final IdempotentConsumer consumer;
    private final FleetCategories categories;

    VehicleCategoryChangedListener(IdempotentConsumer consumer, FleetCategories categories) {
        this.consumer = consumer;
        this.categories = categories;
    }

    @RabbitListener(queues = QUEUE)
    void on(EventEnvelope<VehicleCategoryChanged> message) {
        consumer.process(QUEUE, message, changed ->
                categories.categoryChanged(changed.categoryCode(), changed.name(), message.occurredAt()));
    }
}
