package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.fleet.StationCapacityChanged;
import pt.rentporto.events.rental.VehicleReturned;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * A one-way rental takes its vehicle away from the pick-up station for good: the station stays taken up from the day
 * of the pick-up until the vehicle is returned elsewhere and the Fleet has published the new capacity of the station.
 * Whatever order those two events arrive in, the station never shows one vehicle too many.
 */
@BookingServiceTest
class OneWayRuleTest {

    private static final String RETURNED_QUEUE = "booking.reservation.vehicle-returned";
    private static final String CAPACITY_QUEUE = "booking.reservation.station-capacity-changed";
    private static final LocalDate TODAY = LocalDate.now();
    private static final LocalDate PICKUP = TODAY.plusDays(30);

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
    private TransactionTemplate transaction;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aOneWayReservationTakesUpThePickUpStationFromThePickUpDayToTheEndOfTheHorizonAndBeyond() throws Exception {
        String category = category(2);

        book(category, "OPO", "MAT");

        assertThat(available(category, "OPO", TODAY.plusDays(1), TODAY.plusDays(3))).isEqualTo(2);
        assertThat(available(category, "OPO", PICKUP, PICKUP.plusDays(2))).isEqualTo(1);
        assertThat(available(category, "OPO", TODAY.plusDays(85), TODAY.plusDays(90))).isEqualTo(1);
        assertThat(available(category, "OPO", TODAY.plusDays(100), TODAY.plusDays(103))).isEqualTo(1);
    }

    @Test
    void aRoundTripReservationLeavesTheStationFreeAfterItsReturn() throws Exception {
        String category = category(2);

        book(category, "OPO", "OPO");

        assertThat(available(category, "OPO", PICKUP, PICKUP.plusDays(2))).isEqualTo(1);
        assertThat(available(category, "OPO", PICKUP.plusDays(4), PICKUP.plusDays(6))).isEqualTo(2);
    }

    @Test
    void theReturnAloneDoesNotFreeTheStationUntilTheFleetPublishesItsNewCapacity() throws Exception {
        String category = category(2);
        UUID reservation = book(category, "OPO", "MAT");
        Instant returnedAt = Instant.now();

        deliver(RETURNED_QUEUE, RoutingKeys.VEHICLE_RETURNED, returned(reservation), returnedAt);

        assertThat(available(category, "OPO", PICKUP.plusDays(5), PICKUP.plusDays(7))).isEqualTo(1);
        assertThat(reservation(reservation).holdsOpenOccupation()).isTrue();

        deliver(CAPACITY_QUEUE, RoutingKeys.STATION_CAPACITY_CHANGED,
                new StationCapacityChanged("OPO", category, 1), returnedAt.plusSeconds(1));

        assertThat(available(category, "OPO", PICKUP.plusDays(5), PICKUP.plusDays(7))).isEqualTo(1);
        assertThat(available(category, "OPO", TODAY.plusDays(100), TODAY.plusDays(101))).isEqualTo(1);
        assertThat(reservation(reservation).holdsOpenOccupation()).isFalse();
    }

    @Test
    void aNewCapacityThatArrivesBeforeTheReturnShowsOneVehicleTooFewNeverOneTooMany() throws Exception {
        String category = category(2);
        UUID reservation = book(category, "OPO", "MAT");
        Instant returnedAt = Instant.now();

        deliver(CAPACITY_QUEUE, RoutingKeys.STATION_CAPACITY_CHANGED,
                new StationCapacityChanged("OPO", category, 1), returnedAt.plusSeconds(1));

        assertThat(available(category, "OPO", PICKUP.plusDays(5), PICKUP.plusDays(7))).isZero();

        deliver(RETURNED_QUEUE, RoutingKeys.VEHICLE_RETURNED, returned(reservation), returnedAt);

        assertThat(available(category, "OPO", PICKUP.plusDays(5), PICKUP.plusDays(7))).isEqualTo(1);
        assertThat(reservation(reservation).holdsOpenOccupation()).isFalse();
    }

    private String category(int capacityAtPorto) {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged("OPO", code, capacityAtPorto, Instant.now().minusSeconds(60));
        return code;
    }

    private UUID book(String category, String pickupStation, String returnStation) throws Exception {
        UUID customer = UUID.randomUUID();
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, PICKUP))));
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, pickupStation, returnStation, PICKUP, PICKUP.plusDays(3))))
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

    private int available(String category, String station, LocalDate from, LocalDate to) throws Exception {
        String response = mockMvc.perform(MockMvcRequestBuilders.get("/availability")
                        .param("pickupStation", station)
                        .param("returnStation", station)
                        .param("from", from + "T09:00:00Z")
                        .param("to", to + "T09:00:00Z"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Integer> available = JsonPath.read(response, "$[?(@.categoryCode == '" + category + "')].available");
        return available.getFirst();
    }

    private void deliver(String queue, String routingKey, Object event, Instant occurredAt) {
        UUID id = UUID.randomUUID();
        rabbit.convertAndSend(Exchanges.EVENTS, routingKey, new EventEnvelope<>(
                id, event.getClass().getSimpleName(), 1, occurredAt, id.toString(), event));
        await().atMost(Duration.ofSeconds(15)).until(() -> messaging.handled(queue, id));
    }

    private static VehicleReturned returned(UUID reservation) {
        return new VehicleReturned(UUID.randomUUID(), reservation, "AA-00-BB", "MAT", 12000, 8, List.of());
    }

    private Reservation reservation(UUID id) {
        return transaction.execute(status -> reservations.withId(id).orElseThrow());
    }
}
