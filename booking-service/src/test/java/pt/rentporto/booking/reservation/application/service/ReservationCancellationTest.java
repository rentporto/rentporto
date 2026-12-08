package pt.rentporto.booking.reservation.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.web.testing.TestJwt;

/**
 * A customer, or an agent, cancels a confirmed reservation: free up to 48 hours before the pick-up, one day kept
 * after that. The reservation frees its vehicle, the rest is refunded and {@code ReservationCancelled} is published.
 */
@BookingServiceTest
@RecordApplicationEvents
class ReservationCancellationTest {

    private static final String STATION = "VCT";
    private static final LocalDate FAR = LocalDate.now().plusDays(30);
    private static final LocalDate TOMORROW = LocalDate.now().plusDays(1);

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

    @Test
    void aCancellationUpToFortyEightHoursBeforeThePickUpRefundsTheTotalAndFreesTheVehicle() throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID payment = UUID.randomUUID();
        UUID reservation = confirmed(customer, category, FAR, STATION, payment);
        long total = reservation(reservation).totalCents();
        assertThat(reserved(category, FAR)).containsExactly(1, 1, 1, 1);

        cancel(reservation, customer, "CUSTOMER", "Plans changed")
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/reservations/" + reservation))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationFee.amountCents").value(0))
                .andExpect(jsonPath("$.refundAmount.amountCents").value(total));

        assertThat(reserved(category, FAR)).containsExactly(0, 0, 0, 0);
        assertThat(events.stream(RefundPayment.class)).singleElement().satisfies(refund -> {
            assertThat(refund.paymentId()).isEqualTo(payment);
            assertThat(refund.reservationId()).isEqualTo(reservation);
            assertThat(refund.amountCents()).isEqualTo(total);
            assertThat(refund.reason()).isEqualTo("RESERVATION_CANCELLED");
        });
        String cancelled = cancelledEvent(reservation);
        assertThat((String) JsonPath.read(cancelled, "$.type")).isEqualTo("ReservationCancelled");
        assertThat((String) JsonPath.read(cancelled, "$.payload.customerId")).isEqualTo(customer.toString());
        assertThat(cents(cancelled, "$.payload.cancellationFee.amountCents")).isZero();
        assertThat(cents(cancelled, "$.payload.refundAmount.amountCents")).isEqualTo(total);
    }

    @Test
    void aCancellationLessThanFortyEightHoursBeforeThePickUpKeepsOneDayAndRefundsTheRest() throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID reservation = confirmed(customer, category, TOMORROW, STATION, UUID.randomUUID());
        long total = reservation(reservation).totalCents();
        long oneDay = BigDecimal.valueOf(total).divide(BigDecimal.valueOf(3), 0, RoundingMode.HALF_UP).longValue();

        cancel(reservation, customer, "CUSTOMER", null)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationFee.amountCents").value(oneDay))
                .andExpect(jsonPath("$.refundAmount.amountCents").value(total - oneDay));

        assertThat(reserved(category, TOMORROW)).containsExactly(0, 0, 0, 0);
        assertThat(events.stream(RefundPayment.class)).singleElement()
                .satisfies(refund -> assertThat(refund.amountCents()).isEqualTo(total - oneDay));
        String cancelled = cancelledEvent(reservation);
        assertThat(cents(cancelled, "$.payload.cancellationFee.amountCents")).isEqualTo(oneDay);
        assertThat(cents(cancelled, "$.payload.refundAmount.amountCents")).isEqualTo(total - oneDay);
    }

    @Test
    void aOneWayReservationCancelledNoLongerTakesUpItsStation() throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID reservation = confirmed(customer, category, FAR, "MAT", UUID.randomUUID());
        LocalDate beyond = LocalDate.now().plusDays(100);
        assertThat(reservedOn(category, beyond)).isEqualTo(1);

        cancel(reservation, customer, "CUSTOMER", null).andExpect(status().isAccepted());

        assertThat(reserved(category, FAR)).containsExactly(0, 0, 0, 0);
        assertThat(reservedOn(category, beyond)).isZero();
    }

    @Test
    void anAgentCancelsTheReservationOfAnyCustomer() throws Exception {
        UUID reservation = confirmed(UUID.randomUUID(), category(), FAR, STATION, UUID.randomUUID());

        cancel(reservation, UUID.randomUUID(), "AGENT", "Customer called the desk")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(reservation(reservation).cancellationReason()).isEqualTo("Customer called the desk");
    }

    @Test
    void aReservationAlreadyCancelledOrExpiredCannotBeCancelled() throws Exception {
        String category = category();
        UUID customer = UUID.randomUUID();
        UUID cancelled = confirmed(customer, category, FAR, STATION, UUID.randomUUID());
        cancel(cancelled, customer, "CUSTOMER", null).andExpect(status().isAccepted());
        UUID expired = book(customer, category, FAR, STATION);
        MovingClock clock = new MovingClock(Instant.now().plus(Duration.ofMinutes(16)));
        ReservationExpiry expiry = new ReservationExpiry(reservations, capacity, reservationEvents, transaction, clock);
        while (expiry.expireOverdue() > 0) {
            // a run takes at most a batch, the oldest first, and other tests leave reservations waiting for payment
        }

        for (UUID reservation : List.of(cancelled, expired)) {
            cancel(reservation, customer, "CUSTOMER", null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("RESERVATION_NOT_CANCELLABLE"));
        }
        assertThat(events.stream(RefundPayment.class)).hasSize(1);
        assertThat(cancelledEvents(cancelled)).isEqualTo(1);
    }

    @Test
    void aReservationWaitingForItsPaymentCannotBeCancelled() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID pending = book(customer, category(), FAR, STATION);

        cancel(pending, customer, "CUSTOMER", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_CANCELLABLE"));
        assertThat(reservation(pending).awaitsPayment()).isTrue();
    }

    @Test
    void aCustomerCannotCancelTheReservationOfAnother() throws Exception {
        UUID reservation = confirmed(UUID.randomUUID(), category(), FAR, STATION, UUID.randomUUID());

        cancel(reservation, UUID.randomUUID(), "CUSTOMER", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_OWNED"));
        assertThat(reservation(reservation).cancelledAt()).isNull();
    }

    @Test
    void aReasonLongerThanFiveHundredCharactersIsRejected() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID reservation = confirmed(customer, category(), FAR, STATION, UUID.randomUUID());

        cancel(reservation, customer, "CUSTOMER", "x".repeat(501)).andExpect(status().isBadRequest());
    }

    private ResultActions cancel(UUID reservation, UUID subject, String role, String reason) throws Exception {
        return mockMvc.perform(post("/reservations/{id}/cancellation", reservation)
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(subject.toString(), role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reason == null ? "{}" : "{\"reason\":\"%s\"}".formatted(reason)));
    }

    private String category() {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", 21, 2, Instant.now());
        fleet.capacityChanged(STATION, code, 5, Instant.now());
        return code;
    }

    private UUID confirmed(UUID customer, String category, LocalDate pickup, String returnStation, UUID payment)
            throws Exception {
        UUID reservation = book(customer, category, pickup, returnStation);
        saga.paymentCompleted(reservation, payment);
        assertThat(reservation(reservation).paymentId()).isEqualTo(payment);
        return reservation;
    }

    private UUID book(UUID customer, String category, LocalDate pickup, String returnStation) throws Exception {
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson("""
                        {"customerId":"%s","on":"%s","age":36,"licenseYears":10,"licenseValid":true}
                        """.formatted(customer, pickup))));
        String quote = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, STATION, returnStation, pickup, pickup.plusDays(3))))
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

    private String cancelledEvent(UUID reservation) {
        assertThat(cancelledEvents(reservation)).isEqualTo(1);
        return messaging.outbox(RoutingKeys.RESERVATION_CANCELLED).stream()
                .filter(event -> event.contains(reservation.toString()))
                .findFirst()
                .orElseThrow();
    }

    private long cancelledEvents(UUID reservation) {
        return messaging.outbox(RoutingKeys.RESERVATION_CANCELLED).stream()
                .filter(event -> event.contains(reservation.toString()))
                .count();
    }

    private static long cents(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    private List<Integer> reserved(String category, LocalDate pickup) {
        Map<LocalDate, Integer> byDay = transaction.execute(status ->
                usages.atStation(STATION, pickup, pickup.plusDays(3)).getOrDefault(category, Map.of()));
        return pickup.datesUntil(pickup.plusDays(4)).map(day -> byDay.getOrDefault(day, 0)).toList();
    }

    private int reservedOn(String category, LocalDate day) {
        return transaction.execute(status ->
                usages.atStation(STATION, day, day).getOrDefault(category, Map.of()).getOrDefault(day, 0));
    }

    /**
     * Clock the test sets.
     */
    private static final class MovingClock extends Clock {

        private final Instant now;

        MovingClock(Instant now) {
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
