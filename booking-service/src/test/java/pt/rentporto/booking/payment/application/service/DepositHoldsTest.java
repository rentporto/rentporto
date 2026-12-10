package pt.rentporto.booking.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.repository.Payments;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.web.testing.TestJwt;

/**
 * The counter holds the deposit of a rental on the card of the prepayment of its reservation, through the simulated
 * provider: held without being debited, declined with 422, unanswered with 503 and tried again, and once per
 * idempotency key. It runs in the context of {@link PrepaymentChargingTest}, with a timeout of 500 ms.
 */
@BookingServiceTest
@TestPropertySource(properties = {
        "rentporto.payment.charge-reservations=true",
        "rentporto.payment.provider.timeout=500ms",
        "rentporto.payment.simulated-provider.slow-response=3s"})
class DepositHoldsTest {

    private static final long DEPOSIT = 100000;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Payments payments;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theDepositIsHeldOnTheCardOfTheReservationWithoutBeingDebited() throws Exception {
        Payment prepayment = paid("card_ok");
        UUID rental = UUID.randomUUID();

        String body = hold(rental, prepayment.reservationId(), DEPOSIT, "deposit-" + rental)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTHORIZED"))
                .andExpect(jsonPath("$.amount.amountCents").value(DEPOSIT))
                .andExpect(jsonPath("$.amount.currency").value("EUR"))
                .andReturn().getResponse().getContentAsString();

        Payment deposit = deposit(body);
        assertThat(deposit.status().name()).isEqualTo("SUCCEEDED");
        assertThat(deposit.type().name()).isEqualTo("DEPOSIT");
        assertThat(deposit.providerReference()).startsWith("sim_dp_");
        assertThat(deposit.paymentMethodId()).isEqualTo("card_ok");
        assertThat(deposit.rentalId()).isEqualTo(rental);
        assertThat(deposit.customerId()).isEqualTo(prepayment.customerId());
        assertThat(deposit.amountCents()).isEqualTo(DEPOSIT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment.payments WHERE reservation_id = ? AND type = ?",
                Integer.class, prepayment.reservationId(), "PREPAYMENT")).isEqualTo(1);
    }

    @Test
    void aCardThatApprovesNoExtraChargeStillHoldsTheDeposit() throws Exception {
        Payment prepayment = paid("card_no_extra");
        UUID rental = UUID.randomUUID();

        hold(rental, prepayment.reservationId(), DEPOSIT, "deposit-" + rental).andExpect(status().isCreated());
    }

    @Test
    void aDeclinedCardGetsDepositDeclinedEachTimeItIsAsked() throws Exception {
        Payment prepayment = paid("card_declined");
        UUID rental = UUID.randomUUID();

        for (int i = 0; i < 2; i++) {
            hold(rental, prepayment.reservationId(), DEPOSIT, "deposit-" + rental)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("DEPOSIT_DECLINED"));
        }

        assertThat(depositsOf(prepayment)).containsExactly("FAILED CARD_DECLINED");
    }

    @Test
    void aSlowProviderGetsProviderUnavailableAfterTheTimeoutAndTheAgentCanAskAgain() throws Exception {
        Payment prepayment = paid("card_slow");
        UUID rental = UUID.randomUUID();

        for (int i = 0; i < 2; i++) {
            long started = System.nanoTime();
            hold(rental, prepayment.reservationId(), DEPOSIT, "deposit-" + rental)
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
            assertThat(Duration.ofNanos(System.nanoTime() - started))
                    .isGreaterThanOrEqualTo(Duration.ofMillis(500))
                    .isLessThan(Duration.ofSeconds(3));
        }

        assertThat(depositsOf(prepayment)).containsExactly("FAILED PROVIDER_UNAVAILABLE");
    }

    @Test
    void theSameIdempotencyKeyGetsTheSameDepositAlsoAtTheSameTime() throws Exception {
        Payment prepayment = paid("card_ok");
        UUID rental = UUID.randomUUID();
        String key = "deposit-" + rental;
        List<Future<String>> answers;
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<String> request = () -> hold(rental, prepayment.reservationId(), DEPOSIT, key)
                    .andReturn().getResponse().getContentAsString();
            answers = executor.invokeAll(List.of(request, request));
        }
        String again = hold(rental, prepayment.reservationId(), DEPOSIT, key)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String depositId = JsonPath.read(again, "$.depositId");
        for (Future<String> answer : answers) {
            String body = answer.get();
            if (body.contains("depositId")) {
                assertThat((String) JsonPath.read(body, "$.depositId")).isEqualTo(depositId);
            } else {
                assertThat(body).contains("PROVIDER_UNAVAILABLE");
            }
        }
        assertThat(depositsOf(prepayment)).containsExactly("SUCCEEDED null");
    }

    @Test
    void withoutAnIdempotencyKeyEachRequestHoldsADeposit() throws Exception {
        Payment prepayment = paid("card_ok");
        UUID rental = UUID.randomUUID();

        hold(rental, prepayment.reservationId(), DEPOSIT, null).andExpect(status().isCreated());
        hold(rental, prepayment.reservationId(), DEPOSIT, null).andExpect(status().isCreated());

        assertThat(depositsOf(prepayment)).containsExactly("SUCCEEDED null", "SUCCEEDED null");
    }

    @Test
    void aReservationNotPaidOrRefundedHasNoDeposit() throws Exception {
        Payment failed = prepayment("card_declined");
        transaction.executeWithoutResult(status -> payments.lock(failed.id()).orElseThrow()
                .fail("CARD_DECLINED", Instant.now()));
        Payment refunded = paid("card_ok");
        transaction.executeWithoutResult(status -> payments.addRefundIfAbsent(Payment.refund(
                UUID.randomUUID(), payments.withId(refunded.id()).orElseThrow(), 1000, "RESERVATION_CANCELLED",
                Instant.now())));

        for (UUID reservation : List.of(failed.reservationId(), refunded.reservationId(), UUID.randomUUID())) {
            hold(UUID.randomUUID(), reservation, DEPOSIT, "deposit-" + reservation)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("RESERVATION_NOT_PAID"));
        }
    }

    @Test
    void aDepositOfNothingIsRefused() throws Exception {
        Payment prepayment = paid("card_ok");

        hold(UUID.randomUUID(), prepayment.reservationId(), 0, "deposit-zero")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DEPOSIT_AMOUNT_INVALID"));
        assertThat(depositsOf(prepayment)).isEmpty();
    }

    @Test
    void onlyTheAgentHoldsADeposit() throws Exception {
        Payment prepayment = paid("card_ok");

        mockMvc.perform(post("/internal/deposits")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(prepayment.customerId().toString(),
                                "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID(), prepayment.reservationId(), DEPOSIT)))
                .andExpect(status().isForbidden());
        assertThat(depositsOf(prepayment)).isEmpty();
    }

    private ResultActions hold(UUID rental, UUID reservation, long amountCents, String key) throws Exception {
        var request = post("/internal/deposits")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("agent-" + rental, "AGENT"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(rental, reservation, amountCents));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private static String body(UUID rental, UUID reservation, long amountCents) {
        return """
                {"rentalId":"%s","reservationId":"%s","amount":{"amountCents":%d,"currency":"EUR"}}
                """.formatted(rental, reservation, amountCents);
    }

    private Payment deposit(String body) {
        UUID id = UUID.fromString(JsonPath.read(body, "$.depositId"));
        return transaction.execute(status -> payments.withId(id).orElseThrow());
    }

    private List<String> depositsOf(Payment prepayment) {
        return jdbc.queryForList("""
                SELECT status || ' ' || coalesce(failure_reason, 'null') FROM payment.payments
                WHERE reservation_id = ? AND type = 'DEPOSIT' ORDER BY created_at
                """, String.class, prepayment.reservationId());
    }

    private Payment paid(String card) {
        Payment prepayment = prepayment(card);
        transaction.executeWithoutResult(status -> payments.lock(prepayment.id()).orElseThrow()
                .succeed("sim_ch_" + UUID.randomUUID(), Instant.now()));
        return transaction.execute(status -> payments.withId(prepayment.id()).orElseThrow());
    }

    private Payment prepayment(String card) {
        Payment prepayment = Payment.prepayment(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 30000, card, Instant.now());
        transaction.executeWithoutResult(status -> payments.addPrepaymentIfAbsent(prepayment));
        return prepayment;
    }
}
