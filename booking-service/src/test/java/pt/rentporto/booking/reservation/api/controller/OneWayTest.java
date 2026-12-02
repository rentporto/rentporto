package pt.rentporto.booking.reservation.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.rentporto.booking.testing.TestBookings.driver;
import static pt.rentporto.booking.testing.TestBookings.reserve;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.MutableClock;
import pt.rentporto.booking.testing.TestBookings;
import pt.rentporto.booking.testing.TestFleet;
import pt.rentporto.events.rental.VehicleReturned;
import pt.rentporto.events.topology.RoutingKeys;

/**
 * A one-way rental takes its vehicle to another station (RP-29): it occupies its pick-up station from the pick-up day
 * to the end of the 90-day horizon, and stops once the return and the capacity the Fleet publishes after it have both
 * arrived. In between, the station never shows one vehicle too many.
 */
@BookingServiceTest
class OneWayTest {

    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
    private static final Instant RETURNED_AT = NOW.plusSeconds(3600);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestBookings bookings;

    @Autowired
    private TestFleet fleet;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    private final UUID customer = UUID.randomUUID();
    private final String airport = TestFleet.newStation();
    private final String matosinhos = TestFleet.newStation();

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        bookings.category("CDMR", 21);
        fleet.capacity(airport, "CDMR", 2, NOW);
        driver(customers, customer, 37, 15, true);
    }

    @Test
    void aOneWayRentalOccupiesItsPickUpStationUntilTheEndOfTheHorizon() throws Exception {
        reserveOneWay();

        available(airport, "2027-02-09T10:00:00Z", "2027-02-09T18:00:00Z").andExpect(vehicles(2));
        available(airport, "2027-02-10T10:00:00Z", "2027-02-11T10:00:00Z").andExpect(vehicles(1));
        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(1));
    }

    @Test
    void theReturnAndTheNewCapacityStopTheOpenOccupation() throws Exception {
        UUID reservation = reserveOneWay();

        returned(reservation);
        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(1));

        fleet.capacity(airport, "CDMR", 1, RETURNED_AT.plusSeconds(1));
        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(1));
        available(airport, "2027-02-10T10:00:00Z", "2027-02-11T10:00:00Z").andExpect(vehicles(1));
    }

    @Test
    void aCapacityThatArrivesBeforeTheReturnIsCountedWhenTheReturnArrives() throws Exception {
        UUID reservation = reserveOneWay();

        fleet.capacity(airport, "CDMR", 1, RETURNED_AT.plusSeconds(1));
        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(0));

        returned(reservation);
        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(1));
    }

    @Test
    void aCapacityPublishedBeforeTheReturnDoesNotStopTheOpenOccupation() throws Exception {
        UUID reservation = reserveOneWay();

        returned(reservation);
        fleet.capacity(airport, "CDMR", 2, RETURNED_AT.minusSeconds(1));

        available(airport, "2027-05-01T10:00:00Z", "2027-05-02T10:00:00Z").andExpect(vehicles(1));
    }

    private UUID reserveOneWay() throws Exception {
        UUID quote = bookings.quote("CDMR", airport, matosinhos, Instant.parse("2027-02-10T10:00:00Z"),
                Instant.parse("2027-02-11T10:00:00Z"), LocalDate.parse("1990-01-01"));
        String body = reserve(mockMvc, customer, quote, UUID.randomUUID().toString())
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.reservationId"));
    }

    private void returned(UUID reservation) {
        fleet.publish("booking.reservation.vehicle-returned", RoutingKeys.VEHICLE_RETURNED,
                new VehicleReturned(UUID.randomUUID(), reservation, "AA-00-BB", matosinhos, 1200, 8, List.of()),
                RETURNED_AT);
    }

    private ResultActions available(String station, String from, String to) throws Exception {
        return mockMvc.perform(get("/availability")
                        .param("pickupStation", station)
                        .param("returnStation", station)
                        .param("from", from)
                        .param("to", to))
                .andExpect(status().isOk());
    }

    private static org.springframework.test.web.servlet.ResultMatcher vehicles(int available) {
        return jsonPath("$[?(@.categoryCode == 'CDMR')].available").value(available);
    }
}
