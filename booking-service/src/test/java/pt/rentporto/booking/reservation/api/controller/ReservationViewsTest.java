package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.application.service.ReservationSaga;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * A customer lists only their own reservations; an agent lists the pick-ups expected at a station on a day in Lisbon.
 */
@BookingServiceTest
class ReservationViewsTest {

    private static final String STATION = "VRL";
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.now().plusDays(20);
    private static final LocalDate PICKUP_DAY = LocalDate.now().plusDays(60);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories pricingCategories;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private FleetViews fleet;

    @Autowired
    private ReservationSaga saga;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aCustomerListsOnlyTheirOwnReservationsTheMostRecentFirst() throws Exception {
        String category = category();
        UUID ana = UUID.randomUUID();
        UUID rui = UUID.randomUUID();
        UUID first = book(ana, category, DAY.atTime(9, 0).toInstant(ZoneOffset.UTC));
        saga.paymentCompleted(first, UUID.randomUUID());
        UUID second = book(ana, category, DAY.plusDays(5).atTime(9, 0).toInstant(ZoneOffset.UTC));
        UUID other = book(rui, category, DAY.atTime(9, 0).toInstant(ZoneOffset.UTC));

        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(ana.toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].reservationId").value(second.toString()))
                .andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$[1].reservationId").value(first.toString()))
                .andExpect(jsonPath("$[1].status").value("CONFIRMED"));
        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(rui.toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reservationId").value(other.toString()));
        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(UUID.randomUUID().toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aCustomerGetsA403ForTheReservationOfAnother() throws Exception {
        UUID reservation = book(UUID.randomUUID(), category(), DAY.atTime(9, 0).toInstant(ZoneOffset.UTC));

        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/{id}", reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(UUID.randomUUID().toString(), "CUSTOMER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_OWNED"));
    }

    @Test
    void anAgentSeesThePickUpsExpectedAtAStationOnADayTheEarliestFirst() throws Exception {
        String category = category();
        UUID late = confirmed(category, PICKUP_DAY.atTime(15, 0).toInstant(ZoneOffset.UTC));
        UUID early = confirmed(category, PICKUP_DAY.atTime(8, 0).toInstant(ZoneOffset.UTC));
        book(UUID.randomUUID(), category, PICKUP_DAY.atTime(10, 0).toInstant(ZoneOffset.UTC));
        UUID nextDay = confirmed(category, PICKUP_DAY.plusDays(1).atTime(10, 0).toInstant(ZoneOffset.UTC));
        Instant nearMidnight = PICKUP_DAY.atTime(23, 30).toInstant(ZoneOffset.UTC);
        UUID boundary = confirmed(category, nearMidnight);
        LocalDate boundaryDay = LocalDate.ofInstant(nearMidnight, LISBON);

        List<String> onTheDay = pickUps(PICKUP_DAY);
        List<String> onTheNextDay = pickUps(PICKUP_DAY.plusDays(1));

        if (boundaryDay.equals(PICKUP_DAY)) {
            assertThat(onTheDay).containsExactly(early.toString(), late.toString(), boundary.toString());
            assertThat(onTheNextDay).containsExactly(nextDay.toString());
        } else {
            assertThat(onTheDay).containsExactly(early.toString(), late.toString());
            assertThat(onTheNextDay).containsExactly(boundary.toString(), nextDay.toString());
        }
        assertThat(pickUps(PICKUP_DAY.plusDays(2))).isEmpty();
    }

    private List<String> pickUps(LocalDate date) throws Exception {
        String response = mockMvc.perform(MockMvcRequestBuilders.get("/reservations")
                        .param("station", STATION)
                        .param("date", date.toString())
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("balcao", "AGENT")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$[*].reservationId");
    }

    private String category() {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, code, 10, Instant.now());
        return code;
    }

    private UUID confirmed(String category, Instant pickupAt) throws Exception {
        UUID reservation = book(UUID.randomUUID(), category, pickupAt);
        saga.paymentCompleted(reservation, UUID.randomUUID());
        return reservation;
    }

    private UUID book(UUID customer, String category, Instant pickupAt) throws Exception {
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, LocalDate.ofInstant(pickupAt, LISBON)))));
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%s","returnAt":"%s"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, STATION, STATION, pickupAt,
                                        pickupAt.plus(Duration.ofDays(2)))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reservation = mockMvc.perform(post("/reservations")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quoteId":"%s","paymentMethodId":"card_ok"}
                                """.formatted((String) JsonPath.read(quote, "$.quoteId"))))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(reservation, "$.reservationId"));
    }
}
