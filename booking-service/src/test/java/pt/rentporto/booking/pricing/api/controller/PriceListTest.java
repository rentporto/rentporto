package pt.rentporto.booking.pricing.api.controller;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.VehicleCategoryChanged;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * The pricing manager edits the price list (RP-22). Who may call each endpoint is checked by the AuthorizationTest.
 */
@BookingServiceTest
class PriceListTest {

    private static final String MANAGER = TestJwt.bearer("gestor", "PRICING_MANAGER");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @Test
    void aCategoryPublishedByTheFleetCanBeRated() throws Exception {
        publishCategory("IDMR", "Intermediate");

        put("/rate-cards/IDMR", """
                {"categoryCode": "IDMR", "dailyRate": {"amountCents": 5500, "currency": "EUR"}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyRate.amountCents").value(5500));
        mockMvc.perform(get("/rate-cards/IDMR").header(HttpHeaders.AUTHORIZATION, MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryCode").value("IDMR"))
                .andExpect(jsonPath("$.dailyRate.amountCents").value(5500));
    }

    @Test
    void aCategoryTheFleetHasNotPublishedCannotBeRated() throws Exception {
        put("/rate-cards/XXXX", """
                {"categoryCode": "XXXX", "dailyRate": {"amountCents": 5500, "currency": "EUR"}}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_PUBLISHED"));
    }

    @Test
    void theCategoryOfTheRateCardMustBeTheOneOfThePath() throws Exception {
        put("/rate-cards/IDMR", """
                {"categoryCode": "CDMR", "dailyRate": {"amountCents": 5500, "currency": "EUR"}}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_LIST"));
    }

    @Test
    void aCategoryWithoutARateCardIsNotFound() throws Exception {
        mockMvc.perform(get("/rate-cards/ZZZZ").header(HttpHeaders.AUTHORIZATION, MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RATE_CARD_NOT_FOUND"));
    }

    @Test
    void theSeasonsAreReplacedAsAWholeAndCannotOverlap() throws Exception {
        put("/seasons", """
                [{"name": "High", "from": "2027-07-01", "to": "2027-08-31", "multiplier": 1.5},
                 {"name": "Mid", "from": "2027-06-01", "to": "2027-06-30", "multiplier": 1.2}]""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Mid"))
                .andExpect(jsonPath("$[1].name").value("High"));

        put("/seasons", """
                [{"name": "High", "from": "2027-07-01", "to": "2027-08-31", "multiplier": 1.5},
                 {"name": "Summer", "from": "2027-08-15", "to": "2027-09-15", "multiplier": 1.3}]""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_LIST"));
        mockMvc.perform(get("/seasons").header(HttpHeaders.AUTHORIZATION, MANAGER))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void twoExtrasCannotHaveTheSameCode() throws Exception {
        put("/extras", """
                [{"code": "GPS", "name": "GPS", "pricePerDay": {"amountCents": 800, "currency": "EUR"},
                  "cap": {"amountCents": 6000, "currency": "EUR"}},
                 {"code": "GPS", "name": "Other GPS", "pricePerDay": {"amountCents": 900, "currency": "EUR"},
                  "cap": {"amountCents": 6000, "currency": "EUR"}}]""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_LIST"));
    }

    @Test
    void anyoneCanReadTheExtrasAndTheCoverages() throws Exception {
        mockMvc.perform(get("/extras")).andExpect(status().isOk());
        mockMvc.perform(get("/coverages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'FULL')].excess.amountCents").exists());
    }

    private ResultActions put(String path, String body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.put(path)
                .header(HttpHeaders.AUTHORIZATION, MANAGER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void publishCategory(String code, String name) {
        EventEnvelope<VehicleCategoryChanged> envelope = new EventEnvelope<>(UUID.randomUUID(),
                VehicleCategoryChanged.class.getSimpleName(), 1, Instant.now(), code,
                new VehicleCategoryChanged(code, name, 21, 2));
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.VEHICLE_CATEGORY_CHANGED, envelope);
        await().atMost(Duration.ofSeconds(15))
                .until(() -> messaging.handled("booking.pricing.vehicle-category-changed", envelope.eventId()));
    }
}
