package pt.rentporto.booking.pricing.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Learns the categories the Fleet publishes, so a pricing manager can rate them (Published Language).
 */
@Component
class FleetEventsListener {

    static final String CATEGORY_CHANGED = "booking.pricing.vehicle-category-changed";

    private final IdempotentConsumer consumer;
    private final PriceListManagement priceList;

    FleetEventsListener(IdempotentConsumer consumer, PriceListManagement priceList) {
        this.consumer = consumer;
        this.priceList = priceList;
    }

    @RabbitListener(queues = CATEGORY_CHANGED)
    void onCategoryChanged(EventEnvelope<VehicleCategoryChanged> message) {
        consumer.process(CATEGORY_CHANGED, message,
                changed -> priceList.categoryPublished(changed.categoryCode(), changed.name()));
    }
}
