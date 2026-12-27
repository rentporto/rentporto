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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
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
 * A prepayment charged through the simulated provider is refunded, fully or in part, once per request, and
 * {@code PaymentRefunded} is published. It runs in the context of {@link PrepaymentChargingTest}, with charging on.
 */
@BookingServiceTest
@TestPropertySource(properties = {
        "rentporto.payment.charge-reservations=true",
        "rentporto.payment.provider.timeout=500ms",
        "rentporto.payment.simulated-provider.slow-response=3s"})
class PaymentRefundsTest {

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
    private Payments payments;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private Reservations reservations;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aFullRefundIsRecordedByTheProviderAndPublished() throws Exception {
        UUID customer = UUID.randomUUID();
        Payment prepayment = charged(book(customer, "card_ok"));

        publish(new RefundPayment(prepayment.id(), prepayment.reservationId(), prepayment.amountCents(),
                "RESERVATION_EXPIRED"));

        Payment refund = awaitRefund(prepayment, PaymentStatus.SUCCEEDED);
        assertThat(refund.providerReference()).startsWith("sim_rf_");
        assertThat(refund.amountCents()).isEqualTo(prepayment.amountCents());
        assertThat(refund.refundReason()).isEqualTo("RESERVATION_EXPIRED");
        String message = awaitRefundedMessage(prepayment.reservationId());
        assertThat((String) JsonPath.read(message, "$.type")).isEqualTo("PaymentRefunded");
        assertThat((String) JsonPath.read(message, "$.payload.paymentId")).isEqualTo(prepayment.id().toString());
        assertThat((String) JsonPath.read(message, "$.payload.customerId")).isEqualTo(customer.toString());
        assertThat(((Number) JsonPath.read(message, "$.payload.amount.amountCents")).longValue())
                .isEqualTo(prepayment.amountCents());
    }

    @Test
    void aPartialRefundGivesBackOnlyItsAmount() throws Exception {
        Payment prepayment = charged(book(UUID.randomUUID(), "card_no_extra"));
        long amount = prepayment.amountCents() - 4500;

        publish(new RefundPayment(prepayment.id(), prepayment.reservationId(), amount, "NO_SHOW"));

        assertThat(awaitRefund(prepayment, PaymentStatus.SUCCEEDED).amountCents()).isEqualTo(amount);
        String message = awaitRefundedMessage(prepayment.reservationId());
        assertThat(((Number) JsonPath.read(message, "$.payload.amount.amountCents")).longValue()).isEqualTo(amount);
    }

    @Test
    void aCancelledReservationIsRefundedEndToEnd() throws Exception {
        UUID customer = UUID.randomUUID();
        Payment prepayment = charged(book(customer, "card_ok"));
        await().atMost(Duration.ofSeconds(10)).until(() ->
                reservations.withId(prepayment.reservationId()).orElseThrow().status() == ReservationStatus.CONFIRMED);

        mockMvc.perform(post("/reservations/{id}/cancellation", prepayment.reservationId())
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted());

        Payment refund = awaitRefund(prepayment, PaymentStatus.SUCCEEDED);
        assertThat(refund.amountCents()).isEqualTo(prepayment.amountCents());
        assertThat(refund.refundReason()).isEqualTo("RESERVATION_CANCELLED");
        awaitRefundedMessage(prepayment.reservationId());
    }

    @Test
    void theSameRequestDeliveredTwiceRefundsOnce() throws Exception {
        Payment prepayment = charged(book(UUID.randomUUID(), "card_ok"));
        RefundPayment request = new RefundPayment(prepayment.id(), prepayment.reservationId(),
                prepayment.amountCents(), "RESERVATION_EXPIRED");

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            executor.invokeAll(List.<Callable<Object>>of(() -> publish(request), () -> publish(request)));
        }
        awaitRefund(prepayment, PaymentStatus.SUCCEEDED);
        publish(request);

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5)).until(() ->
                refundedMessages(prepayment.reservationId()).size() == 1);
        assertThat(refunds(prepayment)).isEqualTo(1);
    }

    @Test
    void aRequestWithoutThePaymentFindsThePrepaymentOfTheReservation() throws Exception {
        Payment prepayment = charged(book(UUID.randomUUID(), "card_ok"));

        publish(new RefundPayment(null, prepayment.reservationId(), 1000, "RESERVATION_CANCELLED"));

        assertThat(awaitRefund(prepayment, PaymentStatus.SUCCEEDED).amountCents()).isEqualTo(1000);
    }

    @Test
    void nothingIsRefundedWithoutAPrepaymentThatSucceededOrBeyondIt() throws Exception {
        UUID declined = book(UUID.randomUUID(), "card_declined");
        Payment failed = awaitPrepayment(declined, PaymentStatus.FAILED);
        Payment prepayment = charged(book(UUID.randomUUID(), "card_ok"));
        UUID unknown = UUID.randomUUID();

        publish(new RefundPayment(failed.id(), declined, 1000, "RESERVATION_CANCELLED"));
        publish(new RefundPayment(
                prepayment.id(), prepayment.reservationId(), prepayment.amountCents() + 1, "NO_SHOW"));
        publish(new RefundPayment(prepayment.id(), unknown, 1000, "NO_SHOW"));
        publish(new RefundPayment(null, unknown, 1000, "NO_SHOW"));

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5)).until(() ->
                refunds(failed) == 0 && refunds(prepayment) == 0);
        assertThat(refundedMessages(declined)).isEmpty();
        assertThat(refundedMessages(prepayment.reservationId())).isEmpty();
    }

    @Test
    void aRefundTheProviderDidNotAnswerIsSentAgainWhenTheRequestComesAgain() throws Exception {
        Payment prepayment = charged(book(UUID.randomUUID(), "card_ok"));
        RefundPayment request = new RefundPayment(prepayment.id(), prepayment.reservationId(),
                prepayment.amountCents(), "RESERVATION_EXPIRED");
        CircuitBreaker breaker = circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("payment-provider");
        breaker.transitionToOpenState();
        try {
            publish(request);

            Payment unanswered = awaitRefund(prepayment, PaymentStatus.FAILED);
            assertThat(unanswered.failureReason()).isEqualTo("PROVIDER_UNAVAILABLE");
            assertThat(refundedMessages(prepayment.reservationId())).isEmpty();
        } finally {
            breaker.transitionToClosedState();
        }

        publish(request);

        Payment refund = awaitRefund(prepayment, PaymentStatus.SUCCEEDED);
        assertThat(refund.failureReason()).isNull();
        assertThat(refunds(prepayment)).isEqualTo(1);
        awaitRefundedMessage(prepayment.reservationId());
    }

    private Object publish(RefundPayment request) {
        transaction.executeWithoutResult(status -> events.publishEvent(request));
        return null;
    }

    private Payment charged(UUID reservation) {
        return awaitPrepayment(reservation, PaymentStatus.SUCCEEDED);
    }

    private Payment awaitPrepayment(UUID reservation, PaymentStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> transaction.execute(status ->
                payments.prepaymentOf(reservation).map(Payment::status).orElse(null)) == expected);
        return transaction.execute(status -> payments.prepaymentOf(reservation).orElseThrow());
    }

    private Payment awaitRefund(Payment prepayment, PaymentStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> refund(prepayment).map(Payment::status).orElse(null)
                == expected);
        return refund(prepayment).orElseThrow();
    }

    private Optional<Payment> refund(Payment prepayment) {
        return transaction.execute(status -> payments.lockRefundOf(prepayment.id()));
    }

    private long refunds(Payment prepayment) {
        return payments.ofReservation(prepayment.reservationId()).stream()
                .filter(payment -> prepayment.id().equals(payment.refundOf()))
                .count();
    }

    private String awaitRefundedMessage(UUID reservation) {
        await().atMost(Duration.ofSeconds(10)).until(() -> refundedMessages(reservation).size() == 1);
        return refundedMessages(reservation).getFirst();
    }

    private List<String> refundedMessages(UUID reservation) {
        return messaging.outbox(RoutingKeys.PAYMENT_REFUNDED).stream()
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
