package pt.rentporto.booking.reservation.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static pt.rentporto.booking.testing.TestBookings.driver;
import static pt.rentporto.booking.testing.TestBookings.reserve;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.MutableClock;
import pt.rentporto.booking.testing.TestBookings;
import pt.rentporto.booking.testing.TestFleet;

/**
 * No overbooking (RP-35): with a single vehicle available, simultaneous requests against a real PostgreSQL are never
 * both accepted; the others get {@code NO_AVAILABILITY}. Each race runs 20 times in a row, so a lock that only works
 * most of the time fails.
 */
@BookingServiceTest
class ConcurrentReservationsTest {

    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2027-02-10T10:00:00Z");
    private static final Instant RETURN = Instant.parse("2027-02-13T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestBookings bookings;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @RepeatedTest(20)
    void twoSimultaneousRequestsForTheLastVehicleAreNeverBothAccepted() throws Exception {
        assertOnlyOneIsAccepted(race(2));
    }

    @RepeatedTest(20)
    void tenSimultaneousRequestsForTheLastVehicleAcceptOnlyOne() throws Exception {
        assertOnlyOneIsAccepted(race(10));
    }

    private static void assertOnlyOneIsAccepted(List<MockHttpServletResponse> answers) throws Exception {
        List<Integer> statuses = answers.stream().map(MockHttpServletResponse::getStatus).toList();
        assertThat(statuses).as("the answers %s", statuses).containsOnly(202, 409);
        assertThat(statuses).as("the answers %s", statuses).filteredOn(status -> status == 202).hasSize(1);
        for (MockHttpServletResponse answer : answers) {
            if (answer.getStatus() == 409) {
                assertThat((String) JsonPath.read(answer.getContentAsString(), "$.code")).isEqualTo("NO_AVAILABILITY");
            }
        }
    }

    private List<MockHttpServletResponse> race(int customerCount) throws Exception {
        clock.set(NOW);
        String station = TestFleet.newStation();
        bookings.category("CDMR", 21);
        bookings.capacity(station, "CDMR", 1, NOW);
        List<UUID> customerIds = new ArrayList<>();
        List<UUID> quotes = new ArrayList<>();
        for (int i = 0; i < customerCount; i++) {
            UUID customer = UUID.randomUUID();
            driver(customers, customer, 37, 15, true);
            customerIds.add(customer);
            quotes.add(bookings.quote("CDMR", station, station, PICKUP, RETURN, LocalDate.parse("1990-01-01")));
        }

        CountDownLatch start = new CountDownLatch(1);
        List<Future<MockHttpServletResponse>> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(customerCount)) {
            for (int i = 0; i < customerCount; i++) {
                UUID customer = customerIds.get(i);
                UUID quote = quotes.get(i);
                answers.add(pool.submit(() -> {
                    start.await();
                    return reserve(mockMvc, customer, quote, UUID.randomUUID().toString()).andReturn().getResponse();
                }));
            }
            start.countDown();
        }
        List<MockHttpServletResponse> responses = new ArrayList<>();
        for (Future<MockHttpServletResponse> answer : answers) {
            responses.add(answer.get());
        }
        return responses;
    }
}
