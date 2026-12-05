package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * A customer books a quote: in one transaction the days of the period are taken up at the pick-up station, the
 * reservation waits for its payment and the payment module is asked to charge it.
 */
@BookingServiceTest
@RecordApplicationEvents
class ReservationsTest {

    private static final String STATION = "MAT";
    private static final LocalDate PICKUP = LocalDate.now().plusDays(30);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories pricingCategories;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private FleetViews fleet;

    @Autowired
    private CapacityUsages usages;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private ApplicationEvents events;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aValidQuoteWithCapacityIsBookedAndWaitsForItsPayment() throws Exception {
        String category = category(2);
        UUID customer = driver();
        UUID quote = quote(category, PICKUP, 3);

        MvcResult created = book(customer, "key-1", quote)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.customerId").value(customer.toString()))
                .andExpect(jsonPath("$.quoteId").value(quote.toString()))
                .andExpect(jsonPath("$.categoryCode").value(category))
                .andExpect(jsonPath("$.total.amountCents").isNumber())
                .andExpect(jsonPath("$.paymentDeadline").isNotEmpty())
                .andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.reservationId");

        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith("/reservations/" + id);
        mockMvc.perform(MockMvcRequestBuilders.get(created.getResponse().getHeader(HttpHeaders.LOCATION))
                        .header(HttpHeaders.AUTHORIZATION, token(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        assertThat(reserved(category, PICKUP, PICKUP.plusDays(4)))
                .containsExactly(1, 1, 1, 1, 0);
        assertThat(events.stream(ReservationPaymentRequested.class))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.reservationId()).isEqualTo(UUID.fromString(id));
                    assertThat(event.customerId()).isEqualTo(customer);
                    assertThat(event.paymentMethodId()).isEqualTo("card_ok");
                    assertThat(event.amountCents()).isEqualTo(
                            ((Number) JsonPath.read(created.getResponse().getContentAsString(),
                                    "$.total.amountCents")).longValue());
                });
    }

    @Test
    void aPeriodWithOneDaySoldOutIsNotBookedAndTakesUpNothing() throws Exception {
        String category = category(1);
        transaction.executeWithoutResult(status -> usages.save(
                CapacityUsage.of(new StationCategory(STATION, category), PICKUP.plusDays(2), 1)));
        UUID customer = driver();

        book(customer, "key-1", quote(category, PICKUP, 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_AVAILABILITY"));

        assertThat(reserved(category, PICKUP, PICKUP.plusDays(3))).containsExactly(0, 0, 1, 0);
        assertThat(events.stream(ReservationPaymentRequested.class)).isEmpty();
    }

    @Test
    void aQuoteAlreadyBookedCannotBeBookedAgain() throws Exception {
        String category = category(5);
        UUID first = driver();
        UUID second = driver();
        UUID quote = quote(category, PICKUP, 2);

        book(first, "key-1", quote).andExpect(status().isAccepted());
        book(second, "key-2", quote)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_ALREADY_USED"));
        book(first, "key-3", quote)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_ALREADY_USED"));

        assertThat(reserved(category, PICKUP, PICKUP.plusDays(2))).containsExactly(1, 1, 1);
    }

    @Test
    void theSameIdempotencyKeyGetsTheSameReservationAndTakesUpTheDaysOnce() throws Exception {
        String category = category(5);
        UUID customer = driver();
        UUID quote = quote(category, PICKUP, 2);

        String first = book(customer, "same-key", quote).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String repeated = book(customer, "same-key", quote).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(repeated, "$.reservationId"))
                .isEqualTo(JsonPath.read(first, "$.reservationId"));
        assertThat(reserved(category, PICKUP, PICKUP.plusDays(2))).containsExactly(1, 1, 1);
        assertThat(events.stream(ReservationPaymentRequested.class)).hasSize(1);
    }

    @Test
    void aPickUpMoreThan90DaysAwayIsRefused() throws Exception {
        String category = category(5);
        UUID customer = driver();

        book(customer, "key-1", quote(category, LocalDate.now().plusDays(92), 2))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BEYOND_BOOKING_HORIZON"));
    }

    @Test
    void twoCustomersForTheLastVehicleAreNeverBothAccepted() throws Exception {
        String category = category(1);
        UUID first = driver();
        UUID second = driver();
        UUID firstQuote = quote(category, PICKUP, 3);
        UUID secondQuote = quote(category, PICKUP.plusDays(2), 3);

        List<Integer> statuses;
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = executor.invokeAll(List.<Callable<Integer>>of(
                    () -> book(first, "key-1", firstQuote).andReturn().getResponse().getStatus(),
                    () -> book(second, "key-2", secondQuote).andReturn().getResponse().getStatus()));
            statuses = results.stream().map(ReservationsTest::statusOf).toList();
        }

        assertThat(statuses).containsExactlyInAnyOrder(202, 409);
        assertThat(reserved(category, PICKUP.plusDays(2), PICKUP.plusDays(3))).containsExactly(1, 1);
    }

    @Test
    void aCustomerReadsOnlyTheirOwnReservationsAndAnAgentReadsAny() throws Exception {
        String category = category(5);
        UUID customer = driver();
        String id = JsonPath.read(book(customer, "key-1", quote(category, PICKUP, 2))
                .andReturn().getResponse().getContentAsString(), "$.reservationId");

        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/" + id)
                        .header(HttpHeaders.AUTHORIZATION, token(UUID.randomUUID())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_OWNED"));
        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, token(customer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/" + id)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("balcao", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value(id));
    }

    private String category(int capacity) {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, code, capacity, Instant.now());
        return code;
    }

    private UUID driver() {
        UUID customer = UUID.randomUUID();
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, PICKUP))));
        return customer;
    }

    private UUID quote(String category, LocalDate pickup, int days) throws Exception {
        String response = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, STATION, STATION, pickup, pickup.plusDays(days))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(response, "$.quoteId"));
    }

    private ResultActions book(UUID customer, String idempotencyKey, UUID quote) throws Exception {
        return mockMvc.perform(post("/reservations")
                .header(HttpHeaders.AUTHORIZATION, token(customer))
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"quoteId":"%s","paymentMethodId":"card_ok"}
                        """.formatted(quote)));
    }

    private List<Integer> reserved(String category, LocalDate first, LocalDate last) {
        Map<LocalDate, Integer> byDay = transaction.execute(status ->
                usages.atStation(STATION, first, last).getOrDefault(category, Map.of()));
        return first.datesUntil(last.plusDays(1)).map(day -> byDay.getOrDefault(day, 0)).toList();
    }

    private static String token(UUID customer) {
        return TestJwt.bearer(customer.toString(), "CUSTOMER");
    }

    private static Integer statusOf(Future<Integer> result) {
        try {
            return result.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
