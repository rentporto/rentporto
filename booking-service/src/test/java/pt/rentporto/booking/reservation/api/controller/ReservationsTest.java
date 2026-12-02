package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.rentporto.booking.testing.TestBookings.reserve;
import static pt.rentporto.booking.testing.TestBookings.driver;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.reservation.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.MutableClock;
import pt.rentporto.booking.testing.TestBookings;
import pt.rentporto.booking.testing.TestFleet;
import pt.rentporto.web.testing.TestJwt;

/**
 * A customer creates a reservation from a quote (RP-28), after the driver is checked (RP-27). The reservation waits 15
 * minutes for its prepayment, which is asked to the payment module with an internal event.
 */
@BookingServiceTest
@RecordApplicationEvents
class ReservationsTest {

    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
    private static final Instant PICKUP = Instant.parse("2027-02-10T10:00:00Z");
    private static final Instant RETURN = Instant.parse("2027-02-13T10:00:00Z");
    private static final LocalDate ADULT = LocalDate.parse("1990-01-01");
    private static final LocalDate YOUNG = LocalDate.parse("2005-01-01");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestBookings bookings;

    @Autowired
    private ApplicationEvents events;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    private final UUID customer = UUID.randomUUID();
    private final String station = TestFleet.newStation();

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        bookings.category("CDMR", 21);
        bookings.category("PDAR", 25);
        bookings.capacity(station, "CDMR", 1, NOW);
        bookings.capacity(station, "PDAR", 1, NOW);
        driver(customers, customer, 37, 15, true);
    }

    @Test
    void aBookedQuoteIsPendingPaymentFor15MinutesAndItsPaymentIsRequested() throws Exception {
        UUID quote = bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT);

        String body = reserve(mockMvc, customer, quote, UUID.randomUUID().toString())
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        org.hamcrest.Matchers.matchesPattern("http://localhost/reservations/[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.customerId").value(customer.toString()))
                .andExpect(jsonPath("$.quoteId").value(quote.toString()))
                .andExpect(jsonPath("$.categoryCode").value("CDMR"))
                .andExpect(jsonPath("$.rentalPeriod.pickupAt").value("2027-02-10T10:00:00Z"))
                .andExpect(jsonPath("$.paymentDeadline").value("2027-02-01T10:15:00Z"))
                .andReturn().getResponse().getContentAsString();
        UUID reservation = UUID.fromString(JsonPath.read(body, "$.reservationId"));

        assertThat(events.stream(ReservationPaymentRequested.class))
                .filteredOn(event -> event.reservationId().equals(reservation))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.paymentMethodId()).isEqualTo("card_ok");
                    long total = ((Number) JsonPath.read(body, "$.total.amountCents")).longValue();
                    assertThat(event.amountCents()).isEqualTo(total);
                });
        mockMvc.perform(get("/reservations/" + reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        mockMvc.perform(get("/reservations/" + reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(UUID.randomUUID().toString(), "CUSTOMER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        mockMvc.perform(get("/reservations/" + reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("balcao", "AGENT")))
                .andExpect(status().isOk());
    }

    @Test
    void theSameIdempotencyKeyGetsTheSameReservationEvenAfterTheQuoteExpired() throws Exception {
        UUID quote = bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT);
        String key = UUID.randomUUID().toString();

        String first = reserve(mockMvc, customer, quote, key).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        clock.advance(java.time.Duration.ofMinutes(20));
        String second = reserve(mockMvc, customer, quote, key).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(second, "$.reservationId"))
                .isEqualTo(JsonPath.read(first, "$.reservationId"));
    }

    @Test
    void aQuoteIsBookedOnce() throws Exception {
        bookings.capacity(station, "CDMR", 5, NOW.plusSeconds(1));
        UUID quote = bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT);
        reserve(mockMvc, customer, quote, UUID.randomUUID().toString()).andExpect(status().isAccepted());

        reserve(mockMvc, customer, quote, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_ALREADY_USED"));
    }

    @Test
    void theLastVehicleIsBookedOnce() throws Exception {
        reserve(mockMvc, customer, bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT),
                UUID.randomUUID().toString()).andExpect(status().isAccepted());

        reserve(mockMvc, customer, bookings.quote("CDMR", station, station, RETURN.minus(1, ChronoUnit.DAYS),
                RETURN.plus(2, ChronoUnit.DAYS), ADULT), UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_AVAILABILITY"));
        reserve(mockMvc, customer, bookings.quote("CDMR", station, station, RETURN.plus(2, ChronoUnit.DAYS),
                RETURN.plus(4, ChronoUnit.DAYS), ADULT), UUID.randomUUID().toString())
                .andExpect(status().isAccepted());
    }

    @Test
    void aReservationLowersTheAvailabilityOfEveryDayItOccupies() throws Exception {
        bookings.capacity(station, "CDMR", 2, NOW.plusSeconds(1));
        reserve(mockMvc, customer, bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT),
                UUID.randomUUID().toString()).andExpect(status().isAccepted());

        mockMvc.perform(get("/availability").param("pickupStation", station).param("returnStation", station)
                        .param("from", "2027-02-12T10:00:00Z").param("to", "2027-02-16T10:00:00Z"))
                .andExpect(jsonPath("$[?(@.categoryCode == 'CDMR')].available").value(1));
        mockMvc.perform(get("/availability").param("pickupStation", station).param("returnStation", station)
                        .param("from", "2027-02-14T10:00:00Z").param("to", "2027-02-16T10:00:00Z"))
                .andExpect(jsonPath("$[?(@.categoryCode == 'CDMR')].available").value(2));
    }

    @Test
    void aDriverWhoCannotDriveTheCategoryIsRefused() throws Exception {
        UUID young = UUID.randomUUID();
        driver(customers, young, 22, 3, true);

        reserve(mockMvc, young, bookings.quote("PDAR", station, station, PICKUP, RETURN, YOUNG),
                UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DRIVER_NOT_ELIGIBLE"));
    }

    @Test
    void aQuotePricedForAnotherAgeBandIsRefused() throws Exception {
        reserve(mockMvc, customer, bookings.quote("CDMR", station, station, PICKUP, RETURN, YOUNG),
                UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("QUOTE_DRIVER_MISMATCH"));
    }

    @Test
    void withoutTheCustomerServiceNothingIsBooked() throws Exception {
        UUID unchecked = UUID.randomUUID();
        customers.stubFor(com.github.tomakehurst.wiremock.client.WireMock
                .get(urlPathMatching("/internal/customers/" + unchecked + "/.*"))
                .willReturn(aResponse().withStatus(500)));
        UUID quote = bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT);

        reserve(mockMvc, unchecked, quote, UUID.randomUUID().toString())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CUSTOMERS_UNAVAILABLE"));
        driver(customers, unchecked, 37, 15, true);
        reserve(mockMvc, unchecked, quote, UUID.randomUUID().toString()).andExpect(status().isAccepted());
    }

    @Test
    void aCustomerWithoutAProfileIsAskedToFillItIn() throws Exception {
        UUID unknown = UUID.randomUUID();
        customers.stubFor(com.github.tomakehurst.wiremock.client.WireMock
                .get(urlPathMatching("/internal/customers/" + unknown + "/.*"))
                .willReturn(aResponse().withStatus(404)));

        reserve(mockMvc, unknown, bookings.quote("CDMR", station, station, PICKUP, RETURN, ADULT),
                UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DRIVER_PROFILE_MISSING"));
    }

    @Test
    void aReservationIsMadeAtMost90DaysAhead() throws Exception {
        Instant pickup = NOW.plus(91, ChronoUnit.DAYS);
        UUID quote = bookings.quote("CDMR", station, station, pickup, pickup.plus(2, ChronoUnit.DAYS), ADULT);

        reserve(mockMvc, customer, quote, UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BEYOND_BOOKING_HORIZON"));
    }
}
