package pt.rentporto.booking.payment.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentStatus;
import pt.rentporto.booking.payment.domain.repository.Payments;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * A reservation booked is charged with its test card through the simulated provider, end to end: the payment ends
 * {@code SUCCEEDED} or {@code FAILED}, the reservation is confirmed or fails, and a request delivered twice charges
 * once. Charging is switched on, with a short timeout, in a context of its own.
 */
@BookingServiceTest
@TestPropertySource(properties = {
        "rentporto.payment.charge-reservations=true",
        "rentporto.payment.provider.timeout=500ms",
        "rentporto.payment.simulated-provider.slow-response=3s"})
class PrepaymentChargingTest {

    private static final String STATION = "LGS";
    private static final LocalDate PICKUP = LocalDate.now().plusDays(25);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories pricingCategories;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private FleetViews fleet;

    @Autowired
    private Reservations reservations;

    @Autowired
    private Payments payments;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aReservationPaidWithCardOkIsChargedOnceAndConfirmed() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID reservation = book(customer, "card_ok");

        Payment payment = awaitPayment(reservation, PaymentStatus.SUCCEEDED);
        assertThat(payment.providerReference()).startsWith("sim_ch_");
        assertThat(payment.amountCents()).isEqualTo(total(reservation));
        assertThat(payment.customerId()).isEqualTo(customer);
        awaitReservation(reservation, ReservationStatus.CONFIRMED);
        assertThat(publications("PaymentCompleted", reservation)).isEqualTo(1);
        assertThat(publications("PaymentFailed", reservation)).isZero();
        assertThat(paymentFailedMessages(reservation)).isEmpty();
    }

    @Test
    void aDeclinedCardFailsThePaymentWithCardDeclined() throws Exception {
        UUID reservation = book(UUID.randomUUID(), "card_declined");

        assertFailed(reservation, "CARD_DECLINED");
    }

    @Test
    void anUnknownCardFailsThePaymentWithUnknownCard() throws Exception {
        UUID reservation = book(UUID.randomUUID(), "pm_card_visa");

        assertFailed(reservation, "UNKNOWN_CARD");
    }

    @Test
    void aSlowProviderFailsThePaymentWithProviderUnavailableAfterTheTimeoutWhileTheBookingAnswersAtOnce()
            throws Exception {
        long started = System.nanoTime();
        UUID reservation = book(UUID.randomUUID(), "card_slow");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));

        Payment payment = assertFailed(reservation, "PROVIDER_UNAVAILABLE");
        assertThat(Duration.between(payment.createdAt(), payment.completedAt()))
                .isGreaterThanOrEqualTo(Duration.ofMillis(500))
                .isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void anOpenCircuitBreakerFailsThePaymentWithProviderUnavailableWithoutCallingTheProvider() throws Exception {
        CircuitBreaker breaker = circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("payment-provider");
        breaker.transitionToOpenState();
        try {
            UUID reservation = book(UUID.randomUUID(), "card_ok");

            Payment payment = assertFailed(reservation, "PROVIDER_UNAVAILABLE");
            assertThat(payment.providerReference()).isNull();
        } finally {
            breaker.transitionToClosedState();
        }
    }

    @Test
    void theCircuitBreakerOfTheProviderExistsFromTheStart() {
        assertThat(circuitBreakers.getCircuitBreakerRegistry().getAllCircuitBreakers())
                .extracting(CircuitBreaker::getName)
                .contains("payment-provider");
    }

    @Test
    void theSameChargeRequestDeliveredTwiceChargesTheReservationOnce() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID reservation = book(customer, "card_ok");
        ReservationPaymentRequested again =
                new ReservationPaymentRequested(reservation, customer, total(reservation), "card_ok");
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            executor.invokeAll(List.<Callable<Object>>of(
                    () -> publish(again),
                    () -> publish(again)));
        }

        awaitPayment(reservation, PaymentStatus.SUCCEEDED);
        awaitReservation(reservation, ReservationStatus.CONFIRMED);
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5)).until(() ->
                publications("PaymentCompleted", reservation) == 1);
        assertThat(payments.ofReservation(reservation)).hasSize(1);
        assertThat(messaging.outbox(RoutingKeys.RESERVATION_CONFIRMED))
                .filteredOn(event -> event.contains(reservation.toString()))
                .hasSize(1);
    }

    private Payment assertFailed(UUID reservation, String reason) {
        Payment payment = awaitPayment(reservation, PaymentStatus.FAILED);
        assertThat(payment.failureReason()).isEqualTo(reason);
        awaitReservation(reservation, ReservationStatus.PAYMENT_FAILED);
        assertThat(publications("PaymentFailed", reservation)).isEqualTo(1);
        assertThat(publications("PaymentCompleted", reservation)).isZero();
        await().atMost(Duration.ofSeconds(10)).until(() -> paymentFailedMessages(reservation).size() == 1);
        String message = paymentFailedMessages(reservation).getFirst();
        assertThat((String) JsonPath.read(message, "$.type")).isEqualTo("PaymentFailed");
        assertThat((String) JsonPath.read(message, "$.payload.reason")).isEqualTo(reason);
        assertThat((String) JsonPath.read(message, "$.payload.paymentId")).isEqualTo(payment.id().toString());
        assertThat((String) JsonPath.read(message, "$.payload.customerId"))
                .isEqualTo(payment.customerId().toString());
        return payment;
    }

    private Object publish(ReservationPaymentRequested request) {
        transaction.executeWithoutResult(status -> events.publishEvent(request));
        return null;
    }

    private Payment awaitPayment(UUID reservation, PaymentStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> transaction.execute(status ->
                payments.prepaymentOf(reservation).map(Payment::status).orElse(null)) == expected);
        return transaction.execute(status -> payments.prepaymentOf(reservation).orElseThrow());
    }

    private void awaitReservation(UUID reservation, ReservationStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> transaction.execute(status ->
                reservations.withId(reservation).orElseThrow().status()) == expected);
    }

    private long total(UUID reservation) {
        return transaction.execute(status -> reservations.withId(reservation).orElseThrow().totalCents());
    }

    private long publications(String eventType, UUID reservation) {
        return ((Number) entityManager.createNativeQuery("""
                        SELECT count(*) FROM event_publication
                        WHERE event_type LIKE :type AND serialized_event LIKE :reservation
                        """)
                .setParameter("type", "%." + eventType)
                .setParameter("reservation", "%" + reservation + "%")
                .getSingleResult()).longValue();
    }

    private List<String> paymentFailedMessages(UUID reservation) {
        return messaging.outbox(RoutingKeys.PAYMENT_FAILED).stream()
                .filter(event -> event.contains(reservation.toString()))
                .toList();
    }

    private UUID book(UUID customer, String card) throws Exception {
        String category = CategoryCodes.unique();
        pricingCategories.categoryChanged(category, "Group Q - Test", Instant.now());
        priceList.saveRateCard(category, Money.ofCents(4500));
        fleet.categoryChanged(category, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, category, 5, Instant.now());
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, PICKUP))));
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, STATION, STATION, PICKUP, PICKUP.plusDays(3))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reservation = mockMvc.perform(post("/reservations")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quoteId":"%s","paymentMethodId":"%s"}
                                """.formatted((String) JsonPath.read(quote, "$.quoteId"), card)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(reservation, "$.reservationId"));
    }
}
