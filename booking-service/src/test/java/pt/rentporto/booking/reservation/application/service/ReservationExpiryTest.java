package pt.rentporto.booking.reservation.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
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
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * A reservation not paid within 15 minutes expires and frees its vehicle; a payment that arrives after that is
 * refunded in full. The expiry runs with a clock the test moves.
 */
@BookingServiceTest
@RecordApplicationEvents
class ReservationExpiryTest {

    private static final String STATION = "BRG";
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
    private ReservedCapacity capacity;

    @Autowired
    private ReservationEvents reservationEvents;

    @Autowired
    private ReservationSaga saga;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private ApplicationEvents events;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    private final MovingClock clock = new MovingClock();

    @Test
    void aReservationNotPaidWithinFifteenMinutesExpiresFreesItsVehicleAndIsPublished() throws Exception {
        String category = category(1);
        UUID reservation = book(category, STATION);
        ReservationExpiry expiry = expiry();

        clock.at(Instant.now().plus(Duration.ofMinutes(14)));
        expireAll(expiry);
        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.PENDING_PAYMENT);
        assertThat(reserved(category)).containsExactly(1, 1, 1, 1);

        clock.at(Instant.now().plus(Duration.ofMinutes(16)));
        expireAll(expiry);

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reservation(reservation).holdsCapacity()).isFalse();
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        List<String> expired = expiredEvents(reservation);
        assertThat(expired).hasSize(1);
        assertThat((String) JsonPath.read(expired.getFirst(), "$.type")).isEqualTo("ReservationExpired");
        assertThat((String) JsonPath.read(expired.getFirst(), "$.payload.reason")).isEqualTo("PAYMENT_TIMEOUT");

        expireAll(expiry);
        assertThat(expiredEvents(reservation)).hasSize(1);
    }

    @Test
    void aOneWayReservationThatExpiresFreesItsOpenOccupation() throws Exception {
        String category = category(1);
        UUID reservation = book(category, "MAT");

        clock.at(Instant.now().plus(Duration.ofMinutes(16)));
        expireAll(expiry());

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reserved(category)).containsExactly(0, 0, 0, 0);
        assertThat(reservedOn(category, LocalDate.now().plusDays(100))).isZero();
    }

    @Test
    void aPaymentCompletedAfterTheExpiryIsRefundedInFullOnce() throws Exception {
        UUID reservation = book(category(1), STATION);
        clock.at(Instant.now().plus(Duration.ofMinutes(16)));
        expireAll(expiry());
        UUID payment = UUID.randomUUID();

        saga.paymentCompleted(reservation, payment);
        saga.paymentCompleted(reservation, payment);

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(events.stream(RefundPayment.class)).singleElement().satisfies(refund -> {
            assertThat(refund.paymentId()).isEqualTo(payment);
            assertThat(refund.reservationId()).isEqualTo(reservation);
            assertThat(refund.amountCents()).isEqualTo(reservation(reservation).totalCents());
            assertThat(refund.reason()).isEqualTo("RESERVATION_EXPIRED");
        });
        assertThat(messaging.outbox(RoutingKeys.RESERVATION_CONFIRMED))
                .noneMatch(event -> event.contains(reservation.toString()));
    }

    @Test
    void aReservationPaidInTimeNeverExpires() throws Exception {
        UUID reservation = book(category(1), STATION);
        saga.paymentCompleted(reservation, UUID.randomUUID());

        clock.at(Instant.now().plus(Duration.ofMinutes(16)));
        expireAll(expiry());

        assertThat(reservation(reservation).status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(events.stream(RefundPayment.class)).isEmpty();
    }

    /**
     * Expires until nothing is left: a run takes at most a batch, the oldest first, and other tests leave
     * reservations waiting for their payment.
     */
    private static void expireAll(ReservationExpiry expiry) {
        while (expiry.expireOverdue() > 0) {
            // the next run takes the rest
        }
    }

    private ReservationExpiry expiry() {
        return new ReservationExpiry(reservations, capacity, reservationEvents, transaction, clock);
    }

    private String category(int capacityAtStation) {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, code, capacityAtStation, Instant.now());
        return code;
    }

    private UUID book(String category, String returnStation) throws Exception {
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
                                """.formatted(category, STATION, returnStation, PICKUP, PICKUP.plusDays(3))))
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

    private Reservation reservation(UUID id) {
        return transaction.execute(status -> reservations.withId(id).orElseThrow());
    }

    private List<String> expiredEvents(UUID reservation) {
        return messaging.outbox(RoutingKeys.RESERVATION_EXPIRED).stream()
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
     * Clock the test moves.
     */
    private static final class MovingClock extends Clock {

        private Instant now = Instant.now();

        void at(Instant instant) {
            now = instant;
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
