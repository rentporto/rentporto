package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * Proof that there is no overbooking (ADR-33, ADR-34): requests released at the same instant against a real
 * PostgreSQL never book more vehicles than the station has, and the ones refused get {@code NO_AVAILABILITY}. Each
 * race runs 20 times in a row, each time with new categories, and several races run at once so that the requests
 * really overlap; without the locks of the booking, both tests fail.
 */
@BookingServiceTest
class OverbookingTest {

    private static final String STATION = "FAO";
    private static final LocalDate PICKUP = LocalDate.now().plusDays(45);

    /**
     * Races run at once in each repetition, each for the last vehicle of its own category. The other vehicle is
     * booked first, so the days already exist and the race is decided by the locks, not by the first insert of a day.
     */
    private static final int PAIRS = 4;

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
    private CapacityUsages usages;

    @Autowired
    private TransactionTemplate transaction;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @RepeatedTest(value = 20, name = "race {currentRepetition} of {totalRepetitions}")
    void twoSimultaneousRequestsForTheLastVehicleAcceptOneAndRefuseTheOtherWithNoAvailability() throws Exception {
        List<String> categories = new ArrayList<>();
        List<Booking> bookings = new ArrayList<>();
        for (int i = 0; i < PAIRS; i++) {
            String category = category(2);
            categories.add(category);
            assertThat(book(new Booking(driver(), quote(category, PICKUP, 3))).getStatus()).isEqualTo(202);
            bookings.add(new Booking(driver(), quote(category, PICKUP, 3)));
            bookings.add(new Booking(driver(), quote(category, PICKUP, 3)));
        }

        List<MockHttpServletResponse> responses = race(bookings);

        for (int i = 0; i < PAIRS; i++) {
            List<MockHttpServletResponse> pair = responses.subList(2 * i, 2 * i + 2);
            assertThat(pair).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(202, 409);
            assertThat(pair).filteredOn(response -> response.getStatus() == 409).singleElement()
                    .satisfies(refused -> assertThat(code(refused)).isEqualTo("NO_AVAILABILITY"));
            assertThat(reserved(categories.get(i), PICKUP, PICKUP.plusDays(3))).containsOnly(2);
            assertThat(bookings.subList(2 * i, 2 * i + 2)).extracting(booking -> booked(booking.customer()))
                    .containsExactlyInAnyOrder(1, 0);
        }
    }

    @RepeatedTest(value = 20, name = "race {currentRepetition} of {totalRepetitions}")
    void manySimultaneousRequestsOverOverlappingPeriodsNeverBookMoreThanTheCapacity() throws Exception {
        int capacity = 2;
        String category = category(capacity);
        List<Booking> bookings = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            LocalDate pickup = PICKUP.plusDays(i % 3);
            bookings.add(new Booking(driver(), quote(category, pickup, 3), pickup, pickup.plusDays(3)));
        }

        List<MockHttpServletResponse> responses = race(bookings);

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(202, 409);
        assertThat(responses).filteredOn(response -> response.getStatus() == 409)
                .allSatisfy(refused -> assertThat(code(refused)).isEqualTo("NO_AVAILABILITY"));
        List<Integer> reserved = reserved(category, PICKUP, PICKUP.plusDays(5));
        assertThat(reserved).allSatisfy(day -> assertThat(day).isBetween(0, capacity));
        assertThat(reserved).contains(capacity);
        List<Integer> expected = new ArrayList<>();
        for (LocalDate day = PICKUP; !day.isAfter(PICKUP.plusDays(5)); day = day.plusDays(1)) {
            LocalDate current = day;
            expected.add((int) bookings.stream()
                    .filter(booking -> responses.get(bookings.indexOf(booking)).getStatus() == 202)
                    .filter(booking -> !current.isBefore(booking.firstDay()) && !current.isAfter(booking.lastDay()))
                    .count());
        }
        assertThat(reserved).as("the days taken up are those of the reservations accepted").isEqualTo(expected);
        assertThat(bookings).extracting(booking -> booked(booking.customer())).containsOnly(0, 1);
    }

    /**
     * Sends every booking at the same instant: each thread waits at a barrier until all are ready.
     */
    private List<MockHttpServletResponse> race(List<Booking> bookings) throws Exception {
        CyclicBarrier start = new CyclicBarrier(bookings.size());
        List<Callable<MockHttpServletResponse>> requests = bookings.stream()
                .<Callable<MockHttpServletResponse>>map(booking -> () -> {
                    start.await(10, TimeUnit.SECONDS);
                    return book(booking);
                })
                .toList();
        try (ExecutorService executor = Executors.newFixedThreadPool(bookings.size())) {
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> result : executor.invokeAll(requests, 60, TimeUnit.SECONDS)) {
                responses.add(result.get());
            }
            return responses;
        }
    }

    private MockHttpServletResponse book(Booking booking) throws Exception {
        return mockMvc.perform(post("/reservations")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(booking.customer().toString(), "CUSTOMER"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quoteId":"%s","paymentMethodId":"card_ok"}
                                """.formatted(booking.quote())))
                .andReturn().getResponse();
    }

    private static String code(MockHttpServletResponse response) {
        try {
            return JsonPath.read(response.getContentAsString(), "$.code");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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

    private int booked(UUID customer) {
        return transaction.execute(status -> reservations.ofCustomer(customer)).size();
    }

    private List<Integer> reserved(String category, LocalDate first, LocalDate last) {
        Map<LocalDate, Integer> byDay = transaction.execute(status ->
                usages.atStation(STATION, first, last).getOrDefault(category, Map.of()));
        return first.datesUntil(last.plusDays(1)).map(day -> byDay.getOrDefault(day, 0)).toList();
    }

    /**
     * A customer, the quote they book, and the days it takes up at the station.
     */
    private record Booking(UUID customer, UUID quote, LocalDate firstDay, LocalDate lastDay) {

        Booking(UUID customer, UUID quote) {
            this(customer, quote, PICKUP, PICKUP.plusDays(3));
        }
    }
}
