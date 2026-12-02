package pt.rentporto.booking.reservation.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.FleetTranslation;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.StationCapacityChanged;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Consumes the categories and the capacities the Fleet publishes (Anti-Corruption Layer). A capacity carries no
 * instant of its own, so the instant of its event orders them.
 */
@Component
class FleetEventsTranslator {

    static final String CATEGORY_CHANGED = "booking.reservation.vehicle-category-changed";
    static final String CAPACITY_CHANGED = "booking.reservation.station-capacity-changed";

    private final IdempotentConsumer consumer;
    private final FleetTranslation translation;

    FleetEventsTranslator(IdempotentConsumer consumer, FleetTranslation translation) {
        this.consumer = consumer;
        this.translation = translation;
    }

    @RabbitListener(queues = CATEGORY_CHANGED)
    void onCategoryChanged(EventEnvelope<VehicleCategoryChanged> message) {
        consumer.process(CATEGORY_CHANGED, message, changed -> translation.categoryChanged(
                changed.categoryCode(), changed.name(), changed.minimumAge(), changed.minimumLicenseYears()));
    }

    @RabbitListener(queues = CAPACITY_CHANGED)
    void onCapacityChanged(EventEnvelope<StationCapacityChanged> message) {
        consumer.process(CAPACITY_CHANGED, message, changed -> translation.capacityChanged(
                changed.stationCode(), changed.categoryCode(), changed.capacity(), message.occurredAt()));
    }
}
