package pt.rentporto.booking.testing;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Clock;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import pt.rentporto.messaging.testing.MessagingContainers;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwtDecoder;

/**
 * Starts the service against PostgreSQL and RabbitMQ, with the settings of {@code config/application.yml} and
 * {@code config/booking-service.yml}: the schema checked against the entities, the tables of the service and of each
 * module migrated by Flyway, and the internal events kept in the publication registry. Every test class uses the same
 * settings, so they share one context and one database. The clock is a {@link MutableClock}, and a WireMock server
 * takes the place of the customer-service.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.open-in-view=false",
        "spring.flyway.locations=classpath:db/messaging,classpath:db/shared",
        "spring.modulith.events.republish-outstanding-events-on-restart=true",
        "management.tracing.export.zipkin.enabled=false"})
@AutoConfigureMockMvc
@Import({TestJwtDecoder.class, MessagingContainers.class, MessagingRecords.class, TestFleet.class,
        TestBookings.class, BookingServiceTest.TestClock.class})
@EnableWireMock(@ConfigureWireMock(name = "customer-service", baseUrlProperties = "rentporto.services.customer"))
public @interface BookingServiceTest {

    /**
     * Replaces the clock of the service.
     */
    @TestConfiguration(proxyBeanMethods = false)
    class TestClock {

        @Bean
        Clock clock() {
            return new MutableClock();
        }
    }
}
