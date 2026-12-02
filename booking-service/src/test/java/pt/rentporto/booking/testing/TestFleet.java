package pt.rentporto.booking.testing;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.StationCapacityChanged;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;

/**
 * Publishes what the Fleet publishes, through RabbitMQ, and waits until Reservations has consumed it. Each test uses
 * stations of its own, so the capacity of one test does not count in another.
 */
@Component
public class TestFleet {

    private static final AtomicInteger STATIONS = new AtomicInteger();

    private final RabbitTemplate rabbit;
    private final MessagingRecords messaging;

    TestFleet(RabbitTemplate rabbit, MessagingRecords messaging) {
        this.rabbit = rabbit;
        this.messaging = messaging;
    }

    /**
     * A station nobody else uses; its code has three letters, like those of the Fleet.
     *
     * @return its code
     */
    public static String newStation() {
        return "T" + Integer.toString(36 + STATIONS.getAndIncrement(), 36).toUpperCase();
    }

    public void category(String categoryCode, String name, int minimumAge, int minimumLicenseYears) {
        publish("booking.reservation.vehicle-category-changed", RoutingKeys.VEHICLE_CATEGORY_CHANGED,
                new VehicleCategoryChanged(categoryCode, name, minimumAge, minimumLicenseYears), Instant.now());
    }

    public void capacity(String stationCode, String categoryCode, int capacity, Instant occurredAt) {
        publish("booking.reservation.station-capacity-changed", RoutingKeys.STATION_CAPACITY_CHANGED,
                new StationCapacityChanged(stationCode, categoryCode, capacity), occurredAt);
    }

    /**
     * Publishes an event and waits until a queue of Reservations has consumed it.
     *
     * @param queue      queue of the consumer
     * @param routingKey routing key of the event
     * @param payload    the event
     * @param occurredAt instant of the event
     */
    public <T> void publish(String queue, String routingKey, T payload, Instant occurredAt) {
        EventEnvelope<T> envelope = new EventEnvelope<>(UUID.randomUUID(), payload.getClass().getSimpleName(), 1,
                occurredAt, UUID.randomUUID().toString(), payload);
        rabbit.convertAndSend(Exchanges.EVENTS, routingKey, envelope);
        await().atMost(Duration.ofSeconds(15)).until(() -> messaging.handled(queue, envelope.eventId()));
    }
}
