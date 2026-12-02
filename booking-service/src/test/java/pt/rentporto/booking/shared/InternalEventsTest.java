package pt.rentporto.booking.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.testing.BookingServiceTest;

/**
 * An internal event is stored in the publication registry in the transaction that publishes it, and stays there until
 * its listener completes. If the listener fails, or the service goes down first, the event is handled again when the
 * incomplete publications are resubmitted, which the service does at every startup
 * ({@code spring.modulith.events.republish-outstanding-events-on-restart}).
 */
@BookingServiceTest
@Import(InternalEventsTest.Listener.class)
class InternalEventsTest {

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    IncompleteEventPublications incomplete;

    @Autowired
    EntityManager entityManager;

    @Autowired
    Listener listener;

    @Test
    void anEventWhoseListenerFailedIsHandledWhenResubmitted() {
        TestEvent event = new TestEvent(UUID.randomUUID());

        transaction.executeWithoutResult(status -> events.publishEvent(event));

        await().atMost(Duration.ofSeconds(10)).until(() -> listener.attempts() == 1);
        assertThat(completed(event)).isFalse();

        incomplete.resubmitIncompletePublications(publication -> publication.getEvent().equals(event));

        await().atMost(Duration.ofSeconds(10)).until(() -> completed(event));
        assertThat(listener.attempts()).isEqualTo(2);
    }

    private boolean completed(TestEvent event) {
        return Boolean.TRUE.equals(entityManager.createNativeQuery("""
                        SELECT bool_and(completion_date IS NOT NULL) FROM event_publication
                        WHERE serialized_event LIKE :id
                        """)
                .setParameter("id", "%" + event.id() + "%")
                .getSingleResult());
    }

    record TestEvent(UUID id) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Listener {

        private final AtomicInteger attempts = new AtomicInteger();

        int attempts() {
            return attempts.get();
        }

        @ApplicationModuleListener
        void on(TestEvent event) {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("the first attempt fails, like a service that went down");
            }
        }
    }
}
