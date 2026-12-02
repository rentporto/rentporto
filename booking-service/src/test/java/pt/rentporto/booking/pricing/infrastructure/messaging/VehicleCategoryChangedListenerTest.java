package pt.rentporto.booking.pricing.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;

/**
 * The Fleet publishes {@code VehicleCategoryChanged} and pricing learns the category, once, so that a rate can be set
 * for it.
 */
@BookingServiceTest
class VehicleCategoryChangedListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PriceListManagement priceList;

    @Test
    void aPublishedCategoryCanHaveARate() {
        String code = CategoryCodes.unique();

        awaitHandled(publish(code, "Group Q - Test", NOW));

        assertThat(category(code).name()).isEqualTo("Group Q - Test");
        assertThat(priceList.saveRateCard(code, Money.ofCents(4500)).dailyRate()).isEqualTo(Money.ofCents(4500));
    }

    @Test
    void aChangeRenamesTheCategoryAndAnOlderOneArrivingLateIsIgnored() {
        String code = CategoryCodes.unique();
        awaitHandled(publish(code, "Group Q - Test", NOW));

        awaitHandled(publish(code, "Group Q - Large test", NOW.plusSeconds(60)));
        awaitHandled(publish(code, "Group Q - Old name", NOW.plusSeconds(30)));

        assertThat(category(code).name()).isEqualTo("Group Q - Large test");
    }

    @Test
    void theSameEventTwiceIsAppliedOnce() {
        String code = CategoryCodes.unique();
        EventEnvelope<VehicleCategoryChanged> event = envelope(code, "Group Q - Test", NOW);
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.VEHICLE_CATEGORY_CHANGED, event);
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.VEHICLE_CATEGORY_CHANGED, event);

        awaitHandled(publish(code, "Group Q - After", NOW.plusSeconds(60)));

        assertThat(category(code).name()).isEqualTo("Group Q - After");
    }

    private UUID publish(String code, String name, Instant changedAt) {
        EventEnvelope<VehicleCategoryChanged> envelope = envelope(code, name, changedAt);
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.VEHICLE_CATEGORY_CHANGED, envelope);
        return envelope.eventId();
    }

    private static EventEnvelope<VehicleCategoryChanged> envelope(String code, String name, Instant changedAt) {
        UUID id = UUID.randomUUID();
        return new EventEnvelope<>(id, VehicleCategoryChanged.class.getSimpleName(), 1, changedAt, id.toString(),
                new VehicleCategoryChanged(code, name, 21, 2));
    }

    private void awaitHandled(UUID event) {
        await().atMost(Duration.ofSeconds(15))
                .until(() -> messaging.handled(VehicleCategoryChangedListener.QUEUE, event));
    }

    private PublishedCategory category(String code) {
        entityManager.clear();
        return entityManager.find(PublishedCategory.class, code);
    }
}
