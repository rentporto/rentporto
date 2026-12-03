package pt.rentporto.booking.reservation.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.StationCapacityChanged;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;

/**
 * The Fleet publishes its categories and capacities, and the anti-corruption layer of the reservation module keeps
 * them in the read models, once per event and in the order the Fleet changed them.
 */
@BookingServiceTest
class FleetEventsTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private EntityManager entityManager;

    @Test
    void aCategoryOfTheFleetIsKeptWithItsDriverRequirements() {
        String code = CategoryCodes.unique();

        awaitHandled(VehicleCategoryChangedListener.QUEUE,
                publish(RoutingKeys.VEHICLE_CATEGORY_CHANGED, new VehicleCategoryChanged(code, "Group Q - Van", 23, 3),
                        NOW));
        awaitHandled(VehicleCategoryChangedListener.QUEUE,
                publish(RoutingKeys.VEHICLE_CATEGORY_CHANGED, new VehicleCategoryChanged(code, "Old name", 21, 2),
                        NOW.minusSeconds(60)));

        CategoryView view = find(CategoryView.class, code);
        assertThat(view.name()).isEqualTo("Group Q - Van");
        assertThat(view.minimumAge()).isEqualTo(23);
        assertThat(view.minimumLicenseYears()).isEqualTo(3);
    }

    @Test
    void aCapacityOfTheFleetReplacesThePreviousOneOnceEvenIfDeliveredTwice() {
        String code = CategoryCodes.unique();
        EventEnvelope<StationCapacityChanged> first = envelope(new StationCapacityChanged("OPO", code, 3), NOW);
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.STATION_CAPACITY_CHANGED, first);
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.STATION_CAPACITY_CHANGED, first);
        awaitHandled(StationCapacityChangedListener.QUEUE, first.eventId());

        awaitHandled(StationCapacityChangedListener.QUEUE, publish(RoutingKeys.STATION_CAPACITY_CHANGED,
                new StationCapacityChanged("OPO", code, 2), NOW.plusSeconds(60)));

        assertThat(find(CapacityView.class, new StationCategory("OPO", code)).capacity()).isEqualTo(2);
    }

    private UUID publish(String routingKey, Object event, Instant changedAt) {
        EventEnvelope<Object> envelope = envelope(event, changedAt);
        rabbit.convertAndSend(Exchanges.EVENTS, routingKey, envelope);
        return envelope.eventId();
    }

    private static <T> EventEnvelope<T> envelope(T event, Instant changedAt) {
        UUID id = UUID.randomUUID();
        return new EventEnvelope<>(id, event.getClass().getSimpleName(), 1, changedAt, id.toString(), event);
    }

    private void awaitHandled(String queue, UUID event) {
        await().atMost(Duration.ofSeconds(15)).until(() -> messaging.handled(queue, event));
    }

    private <T> T find(Class<T> type, Object id) {
        entityManager.clear();
        return entityManager.find(type, id);
    }
}
