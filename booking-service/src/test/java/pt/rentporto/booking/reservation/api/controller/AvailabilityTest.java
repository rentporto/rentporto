package pt.rentporto.booking.reservation.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.MutableClock;
import pt.rentporto.booking.testing.TestFleet;

/**
 * Anyone sees the availability of each category at a station for a period (RP-26): the capacity the Fleet published,
 * consumed through the Anti-Corruption Layer, on the fullest day of the period.
 */
@BookingServiceTest
class AvailabilityTest {

    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TestFleet fleet;

    private final String station = TestFleet.newStation();

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        fleet.category("CDMR", "Group C - Compact", 21, 2);
    }

    @Test
    void theCategoriesAndTheCapacitiesOfTheFleetMakeTheAvailability() throws Exception {
        fleet.capacity(station, "CDMR", 4, NOW);

        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.categoryCode == 'CDMR')].categoryName").value("Group C - Compact"))
                .andExpect(available(4));
    }

    @Test
    void aCapacityOlderThanTheOneTakenIsIgnored() throws Exception {
        fleet.capacity(station, "CDMR", 4, NOW);
        fleet.capacity(station, "CDMR", 9, NOW.minusSeconds(60));

        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z").andExpect(available(4));

        fleet.capacity(station, "CDMR", 2, NOW.plusSeconds(60));

        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z").andExpect(available(2));
    }

    @Test
    void aCategoryWithoutCapacityIsUnavailable() throws Exception {
        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z").andExpect(available(0));

        fleet.capacity(station, "CDMR", 0, NOW);

        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z").andExpect(available(0));
    }

    @Test
    void aOneWayRentalAndALongRentalAreCheckedOnEveryDay() throws Exception {
        fleet.capacity(station, "CDMR", 3, NOW);

        availability(station, TestFleet.newStation(), "2027-02-10T10:00:00Z", "2027-02-12T10:00:00Z")
                .andExpect(available(3));
        availability(station, station, "2027-04-25T10:00:00Z", "2027-06-10T10:00:00Z").andExpect(available(3));
    }

    @Test
    void theReturnMustBeAfterThePickUp() throws Exception {
        availability(station, station, "2027-02-10T10:00:00Z", "2027-02-10T10:00:00Z")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_RENTAL_PERIOD"));
    }

    private static ResultMatcher available(int vehicles) {
        return jsonPath("$[?(@.categoryCode == 'CDMR')].available").value(vehicles);
    }

    private ResultActions availability(String pickupStation, String returnStation, String from, String to)
            throws Exception {
        return mockMvc.perform(get("/availability")
                .param("pickupStation", pickupStation)
                .param("returnStation", returnStation)
                .param("from", from)
                .param("to", to));
    }
}
