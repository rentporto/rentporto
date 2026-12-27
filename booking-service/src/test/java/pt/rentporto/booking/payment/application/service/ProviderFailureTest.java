package pt.rentporto.booking.payment.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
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
import pt.rentporto.web.testing.TestJwt;

/**
 * Proof that a payment provider that does not answer only affects the payments (ADR-02, ADR-29, ADR-42): the
 * reservations paid with {@code card_slow} fail and open the {@code payment-provider} circuit breaker, as its metric
 * shows, while search and quotes keep answering, and the first answer closes it again. It runs in the context of
 * {@link PrepaymentChargingTest}, with a timeout of 500 ms.
 */
@BookingServiceTest
@TestPropertySource(properties = {
        "rentporto.payment.charge-reservations=true",
        "rentporto.payment.provider.timeout=500ms",
        "rentporto.payment.simulated-provider.slow-response=3s"})
class ProviderFailureTest {

    private static final String STATION = "VRL";
    private static final LocalDate PICKUP = LocalDate.now().plusDays(35);
    private static final int CAPACITY = 20;

    /** Calls with no answer that open the circuit breaker. */
    private static final int CALLS_TO_OPEN = 5;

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
    private TransactionTemplate transaction;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @Autowired
    private MeterRegistry registry;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    private CircuitBreaker breaker;
    private String category;

    @BeforeEach
    void startWithTheCircuitBreakerClosed() {
        breaker = circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("payment-provider");
        breaker.reset();
        category = CategoryCodes.unique();
        pricingCategories.categoryChanged(category, "Group Q - Test", Instant.now());
        priceList.saveRateCard(category, Money.ofCents(4500));
        fleet.categoryChanged(category, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, category, CAPACITY, Instant.now());
    }

    @AfterEach
    void leaveTheCircuitBreakerClosed() {
        breaker.reset();
    }

    @Test
    void reservationsPaidWithASlowCardFailAndOpenTheCircuitBreaker() throws Exception {
        assertThat(stateInTheMetrics("open")).isZero();

        List<UUID> slow = bookWithCardSlow(CALLS_TO_OPEN);

        for (UUID reservation : slow) {
            awaitReservation(reservation, ReservationStatus.PAYMENT_FAILED);
            assertThat(prepayment(reservation).failureReason()).isEqualTo(Payment.PROVIDER_UNAVAILABLE);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(stateInTheMetrics("open")).isEqualTo(1);
        assertThat(stateInTheMetrics("closed")).isZero();
    }

    /**
     * The circuit breaker is disabled, so that every charge waits for the provider until its timeout.
     */
    @Test
    void searchAndQuotesAnswerWhileTheChargesWaitForTheProvider() throws Exception {
        breaker.transitionToDisabledState();
        List<UUID> slow = bookWithCardSlow(CAPACITY - 1);

        int answeredWhileWaiting = 0;
        while (anyPending(slow)) {
            search();
            quote();
            if (anyPending(slow)) {
                answeredWhileWaiting++;
            }
        }

        assertThat(answeredWhileWaiting).isGreaterThanOrEqualTo(3);
        for (UUID reservation : slow) {
            awaitReservation(reservation, ReservationStatus.PAYMENT_FAILED);
        }
    }

    @Test
    void searchAndQuotesAnswerWhileTheCircuitBreakerIsOpen() throws Exception {
        for (UUID reservation : bookWithCardSlow(CALLS_TO_OPEN)) {
            awaitReservation(reservation, ReservationStatus.PAYMENT_FAILED);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        search().andExpect(jsonPath("$[?(@.categoryCode == '" + category + "')].available").value(CAPACITY));
        quote();

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void theFirstPaymentAnsweredAfterTheWaitIsConfirmedAndClosesTheCircuitBreaker() throws Exception {
        breaker.transitionToOpenState();
        breaker.transitionToHalfOpenState();

        UUID reservation = book("card_ok");

        awaitReservation(reservation, ReservationStatus.CONFIRMED);
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    private double stateInTheMetrics(String state) {
        return registry.get("resilience4j.circuitbreaker.state")
                .tag("name", "payment-provider")
                .tag("state", state)
                .gauge()
                .value();
    }

    private boolean anyPending(List<UUID> booked) {
        return booked.stream().anyMatch(reservation -> transaction.execute(status ->
                payments.prepaymentOf(reservation).map(Payment::status).orElse(PaymentStatus.PENDING))
                == PaymentStatus.PENDING);
    }

    private Payment prepayment(UUID reservation) {
        return transaction.execute(status -> payments.prepaymentOf(reservation).orElseThrow());
    }

    private void awaitReservation(UUID reservation, ReservationStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> transaction.execute(status ->
                reservations.withId(reservation).orElseThrow().status()) == expected);
    }

    private ResultActions search() throws Exception {
        return mockMvc.perform(get("/availability")
                        .param("pickupStation", STATION)
                        .param("returnStation", STATION)
                        .param("from", PICKUP + "T09:00:00Z")
                        .param("to", PICKUP.plusDays(3) + "T09:00:00Z"))
                .andExpect(status().isOk());
    }

    private String quote() throws Exception {
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, STATION, STATION, PICKUP, PICKUP.plusDays(3))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(quote, "$.quoteId");
    }

    private List<UUID> bookWithCardSlow(int count) throws Exception {
        List<UUID> booked = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            booked.add(book("card_slow"));
        }
        return booked;
    }

    private UUID book(String card) throws Exception {
        UUID customer = UUID.randomUUID();
        customers.stubFor(WireMock.get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, PICKUP))));
        String reservation = mockMvc.perform(post("/reservations")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quoteId":"%s","paymentMethodId":"%s"}
                                """.formatted(quote(), card)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(reservation, "$.reservationId"));
    }
}
