package pt.rentporto.booking.reservation.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.rental.RentalStarted;
import pt.rentporto.events.topology.Exchanges;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * A confirmed reservation not picked up 2 hours after its pick-up time becomes a no-show: it frees its vehicle, keeps
 * one day and refunds the rest. A reservation whose vehicle was picked up, as {@code RentalStarted} tells, is
 * fulfilled and never a no-show. The no-shows are marked with a clock the test sets.
 */
@BookingServiceTest
@RecordApplicationEvents
class ReservationNoShowTest {

    private static final String STATION = "AVR";
    private static final LocalDate PICKUP = LocalDate.now().plusDays(1);
    private static final Instant PICKUP_AT = PICKUP.atTime(9, 0).toInstant(ZoneOffset.UTC);
    private static final String QUEUE = "booking.reservation.rental-started";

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
    private PricingApi pricing;

    @Autowired
    private ReservedCapacity capacity;

    @Autowired
    private ReservationEvents reservationEvents;

    @Autowired
    private ApplicationEventPublisher publisher;

    @Autowired
    private ReservationSaga saga;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private ApplicationEvents events;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @Test
    void aReservationNotPickedUpTwoHoursAfterItsTimeBecomesANoShowFreesItsVehicleAndRefundsAllButOneDay()
            throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID payment = UUID.randomUUID();
        UUID reservation = confirmed(customer, category, STATION, payment);
        long total = reservation(reservation).totalCents();
        long oneDay = BigDecimal.valueOf(total).divide(BigDecimal.valueOf(3), 0, RoundingMode.HALF_UP).longValue();

        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(2)).minusSeconds(1));
        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);

        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(2)));

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        assertThat(events.stream(RefundPayment.class)).singleElement().satisfies(refund -> {
            assertThat(refund.paymentId()).isEqualTo(payment);
            assertThat(refund.reservationId()).isEqualTo(reservation);
            assertThat(refund.amountCents()).isEqualTo(total - oneDay);
            assertThat(refund.reason()).isEqualTo("NO_SHOW");
        });
        List<String> noShows = noShowEvents(reservation);
        assertThat(noShows).hasSize(1);
        assertThat((String) JsonPath.read(noShows.getFirst(), "$.type")).isEqualTo("ReservationNoShow");
        assertThat((String) JsonPath.read(noShows.getFirst(), "$.payload.customerId")).isEqualTo(customer.toString());
        assertThat(((Number) JsonPath.read(noShows.getFirst(), "$.payload.retainedAmount.amountCents")).longValue())
                .isEqualTo(oneDay);
        mockMvc.perform(MockMvcRequestBuilders.get("/reservations/{id}", reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"))
                .andExpect(jsonPath("$.refundAmount.amountCents").value(total - oneDay));

        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(3)));
        assertThat(noShowEvents(reservation)).hasSize(1);
        assertThat(events.stream(RefundPayment.class)).hasSize(1);
    }

    @Test
    void aOneWayReservationThatIsANoShowFreesItsOpenOccupation() throws Exception {
        String category = category();
        UUID reservation = confirmed(UUID.randomUUID(), category, "MAT", UUID.randomUUID());
        LocalDate beyond = LocalDate.now().plusDays(100);
        assertThat(reservedOn(category, beyond)).isEqualTo(1);

        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(2)));

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        assertThat(reservedOn(category, beyond)).isZero();
    }

    @Test
    void aReservationPickedUpIsFulfilledOnceAndNeverANoShow() throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID reservation = confirmed(customer, category, STATION, UUID.randomUUID());
        OffsetDateTime pickedUpAt = PICKUP_AT.plusSeconds(600).atOffset(ZoneOffset.UTC);
        RentalStarted started = new RentalStarted(UUID.randomUUID(), reservation, customer, "AA-00-BB", pickedUpAt);

        deliver(started);
        deliver(started);

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.FULFILLED);
        assertThat(reservation(reservation).pickedUpAt()).isEqualTo(pickedUpAt.toInstant());
        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(3)));
        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.FULFILLED);
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);
        assertThat(noShowEvents(reservation)).isEmpty();
        assertThat(events.stream(RefundPayment.class)).isEmpty();
        mockMvc.perform(post("/reservations/{id}/cancellation", reservation)
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_CANCELLABLE"));
    }

    @Test
    void aPickUpOfAReservationAlreadyANoShowChangesNothing() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID reservation = confirmed(customer, category(), STATION, UUID.randomUUID());
        markNoShowsAt(PICKUP_AT.plus(Duration.ofHours(2)));

        deliver(new RentalStarted(UUID.randomUUID(), reservation, customer, "AA-00-BB",
                PICKUP_AT.plus(Duration.ofHours(3)).atOffset(ZoneOffset.UTC)));

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reservation(reservation).pickedUpAt()).isNull();
    }

    private void markNoShowsAt(Instant now) {
        ReservationNoShows noShows = new ReservationNoShows(
                reservations, pricing, capacity, reservationEvents, publisher, transaction, new FixedClock(now));
        while (noShows.markNoShows() > 0) {
            // the batch is limited; the reservations of other tests may come first
        }
    }

    private void deliver(RentalStarted started) {
        UUID id = UUID.randomUUID();
        rabbit.convertAndSend(Exchanges.EVENTS, RoutingKeys.RENTAL_STARTED, new EventEnvelope<>(
                id, RentalStarted.class.getSimpleName(), 1, Instant.now(), id.toString(), started));
        await().atMost(Duration.ofSeconds(15)).until(() -> messaging.handled(QUEUE, id));
    }

    private String category() {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, code, 5, Instant.now());
        return code;
    }

    private UUID confirmed(UUID customer, String category, String returnStation, UUID payment) throws Exception {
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
                                """.formatted(category, STATION, returnStation, PICKUP, PICKUP.plusDays(3))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String booked = mockMvc.perform(post("/reservations")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quoteId":"%s","paymentMethodId":"card_ok"}
                                """.formatted((String) JsonPath.read(quote, "$.quoteId"))))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        UUID reservation = UUID.fromString(JsonPath.read(booked, "$.reservationId"));
        saga.paymentCompleted(reservation, payment);
        return reservation;
    }

    private Reservation reservation(UUID id) {
        return transaction.execute(status -> reservations.withId(id).orElseThrow());
    }

    private List<String> noShowEvents(UUID reservation) {
        return messaging.outbox(RoutingKeys.RESERVATION_NO_SHOW).stream()
                .filter(event -> event.contains(reservation.toString()))
                .toList();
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

    /**
     * Clock the test sets.
     */
    private static final class FixedClock extends Clock {

        private final Instant now;

        FixedClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Europe/Lisbon");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
