package pt.rentporto.booking.reservation.application.service;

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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.PaymentCompleted;
import pt.rentporto.booking.payment.application.model.event.PaymentFailed;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * The payment module tells the reservation module how the prepayment went: a reservation charged is confirmed and
 * announced to the other services with its contract terms, one not charged frees its vehicle. An outcome delivered
 * twice changes the reservation once.
 */
@BookingServiceTest
class ReservationSagaTest {

    private static final String STATION = "TRD";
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
    private Reservations reservations;

    @Autowired
    private CapacityUsages usages;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private MessagingRecords messaging;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aPaymentCompletedConfirmsTheReservationAndPublishesItWithTheContractTerms() throws Exception {
        String category = category(2);
        UUID customer = driver();
        UUID reservation = book(customer, category, STATION, """
                [{"code":"CHILD_SEAT","quantity":2}]""");

        publish(new PaymentCompleted(UUID.randomUUID(), reservation, 30000));

        awaitStatus(reservation, ReservationStatus.CONFIRMED);
        String confirmed = confirmedEvent(reservation);
        assertThat((String) JsonPath.read(confirmed, "$.type")).isEqualTo("ReservationConfirmed");
        assertThat((String) JsonPath.read(confirmed, "$.payload.customerId")).isEqualTo(customer.toString());
        assertThat((String) JsonPath.read(confirmed, "$.payload.categoryCode")).isEqualTo(category);
        assertThat((String) JsonPath.read(confirmed, "$.payload.pickupStation")).isEqualTo(STATION);
        assertThat((String) JsonPath.read(confirmed, "$.payload.returnStation")).isEqualTo(STATION);
        assertThat(cents(confirmed, "$.payload.contractTerms.dailyRate.amountCents")).isEqualTo(4500);
        assertThat((String) JsonPath.read(confirmed, "$.payload.contractTerms.coverage")).isEqualTo("MEDIUM");
        assertThat(cents(confirmed, "$.payload.contractTerms.excess.amountCents")).isPositive();
        assertThat(cents(confirmed, "$.payload.contractTerms.deposit.amountCents")).isPositive();
        assertThat(cents(confirmed, "$.payload.contractTerms.fuelPricePerLitre.amountCents")).isEqualTo(215);
        assertThat(cents(confirmed, "$.payload.contractTerms.refuellingFee.amountCents")).isEqualTo(2500);
        List<String> extras = JsonPath.read(confirmed, "$.payload.contractTerms.extras[*].code");
        assertThat(extras).containsExactly("CHILD_SEAT", "CHILD_SEAT");
        assertThat(cents(confirmed, "$.payload.total.amountCents")).isEqualTo(reservation(reservation).totalCents());
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);
    }

    @Test
    void aPaymentFailedMarksTheReservationAndFreesItsVehicle() throws Exception {
        String category = category(1);
        UUID reservation = book(driver(), category, STATION, "[]");
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);

        publish(new PaymentFailed(UUID.randomUUID(), reservation, "CARD_DECLINED"));

        awaitStatus(reservation, ReservationStatus.PAYMENT_FAILED);
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        assertThat(reservation(reservation).holdsCapacity()).isFalse();
        book(driver(), category, STATION, "[]");
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);
    }

    @Test
    void aOneWayReservationWhosePaymentFailedNoLongerTakesUpItsStation() throws Exception {
        String category = category(1);
        UUID reservation = book(driver(), category, "MAT", "[]");
        assertThat(reservedOn(category, LocalDate.now().plusDays(100))).isEqualTo(1);

        publish(new PaymentFailed(UUID.randomUUID(), reservation, "UNKNOWN_CARD"));

        awaitStatus(reservation, ReservationStatus.PAYMENT_FAILED);
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        assertThat(reservedOn(category, LocalDate.now().plusDays(100))).isZero();
    }

    @Test
    void anOutcomeDeliveredTwiceChangesTheReservationOnce() throws Exception {
        String category = category(2);
        UUID confirmed = book(driver(), category, STATION, "[]");
        UUID failed = book(driver(), category, STATION, "[]");
        assertThat(reserved(category)).containsExactly(2, 2, 2, 2);

        PaymentCompleted completed = new PaymentCompleted(UUID.randomUUID(), confirmed, 30000);
        publish(completed);
        publish(completed);
        PaymentFailed declined = new PaymentFailed(UUID.randomUUID(), failed, "CARD_DECLINED");
        publish(declined);
        publish(declined);

        awaitStatus(confirmed, ReservationStatus.CONFIRMED);
        awaitStatus(failed, ReservationStatus.PAYMENT_FAILED);
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5))
                .until(() -> confirmedEvents(confirmed) == 1);
        assertThat(reservation(confirmed).status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);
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

    private UUID book(UUID customer, String category, String returnStation, String extras) throws Exception {
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":%s,"coverage":"MEDIUM"}
                                """.formatted(category, STATION, returnStation, PICKUP, PICKUP.plusDays(3), extras)))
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

    private void publish(Object event) {
        transaction.executeWithoutResult(status -> events.publishEvent(event));
    }

    private void awaitStatus(UUID id, ReservationStatus expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> reservation(id).status() == expected);
    }

    private Reservation reservation(UUID id) {
        return transaction.execute(status -> reservations.withId(id).orElseThrow());
    }

    private String confirmedEvent(UUID reservation) {
        await().atMost(Duration.ofSeconds(10)).until(() -> confirmedEvents(reservation) == 1);
        return messaging.outbox(RoutingKeys.RESERVATION_CONFIRMED).stream()
                .filter(event -> event.contains(reservation.toString()))
                .findFirst()
                .orElseThrow();
    }

    private long confirmedEvents(UUID reservation) {
        return messaging.outbox(RoutingKeys.RESERVATION_CONFIRMED).stream()
                .filter(event -> event.contains(reservation.toString()))
                .count();
    }

    private static long cents(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    private List<Integer> reserved(String category) {
        Map<LocalDate, Integer> byDay = transaction.execute(status ->
                usages.atStation(STATION, PICKUP, PICKUP.plusDays(3)).getOrDefault(category, Map.of()));
        return PICKUP.datesUntil(PICKUP.plusDays(4)).map(day -> byDay.getOrDefault(day, 0)).toList();
    }

    private int reservedOn(String category, LocalDate day) {
        return transaction.execute(status ->
                usages.atStation(STATION, day, day).getOrDefault(category, Map.of()).getOrDefault(day, 0));
    }
}
