package pt.rentporto.booking.reservation.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;

/**
 * Anyone sees, without logging in, the categories that can still be booked at a station for the days of a period.
 */
@BookingServiceTest
class AvailabilityTest {

    private static final LocalDate FIRST = LocalDate.of(2027, 7, 1);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetViews fleet;

    @Autowired
    private CapacityUsages usages;

    @Autowired
    private TransactionTemplate transaction;

    @Test
    void eachCategoryHasTheLowestAvailabilityAcrossTheDaysOfThePeriod() throws Exception {
        String code = categoryWithCapacity("CMP", 5);
        reserve("CMP", code, FIRST, 1);
        reserve("CMP", code, FIRST.plusDays(2), 3);
        reserve("CMP", code, FIRST.plusDays(9), 5);

        availability("CMP", "2027-07-01T09:00:00Z", "2027-07-04T09:00:00Z")
                .andExpect(status().isOk())
                .andExpect(jsonPath(category(code) + ".categoryName").value("Group Q - Van"))
                .andExpect(jsonPath(category(code) + ".available").value(2));
    }

    @Test
    void aCategoryWithNoCapacityOnOneOfTheDaysAppearsAsUnavailable() throws Exception {
        String full = categoryWithCapacity("TRD", 2);
        reserve("TRD", full, FIRST.plusDays(3), 2);
        String elsewhere = categoryWithCapacity("MAT", 4);

        availability("TRD", "2027-07-01T09:00:00Z", "2027-07-04T09:00:00Z")
                .andExpect(status().isOk())
                .andExpect(jsonPath(category(full) + ".available").value(0))
                .andExpect(jsonPath(category(elsewhere) + ".available").value(0));
        availability("TRD", "2027-07-01T09:00:00Z", "2027-07-03T09:00:00Z")
                .andExpect(jsonPath(category(full) + ".available").value(2));
    }

    @Test
    void aReturnThatIsNotAfterThePickUpIsRejected() throws Exception {
        availability("CMP", "2027-07-04T09:00:00Z", "2027-07-01T09:00:00Z")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
    }

    private String categoryWithCapacity(String station, int capacity) {
        String code = CategoryCodes.unique();
        fleet.categoryChanged(code, "Group Q - Van", 21, 2, Instant.now());
        fleet.capacityChanged(station, code, capacity, Instant.now());
        return code;
    }

    private void reserve(String station, String code, LocalDate day, int reserved) {
        transaction.executeWithoutResult(status ->
                usages.save(CapacityUsage.of(new StationCategory(station, code), day, reserved)));
    }

    private ResultActions availability(String station, String from, String to) throws Exception {
        return mockMvc.perform(get("/availability")
                .param("pickupStation", station)
                .param("returnStation", station)
                .param("from", from)
                .param("to", to));
    }

    private static String category(String code) {
        return "$[?(@.categoryCode == '" + code + "')]";
    }
}
