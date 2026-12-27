package pt.rentporto.booking.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.repository.Payments;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.Money;
import pt.rentporto.events.payment.SettleDeposit;
import pt.rentporto.events.topology.CommandQueues;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;

/**
 * {@code SettleDeposit} from the rental-service captures what is due from the deposit held at pick-up, releases the
 * rest and charges what is above it to the same card, through the simulated provider, once per deposit; then
 * {@code DepositSettled} goes on {@code payment.deposit-settled}. It runs in the context of
 * {@link PrepaymentChargingTest}, with a timeout of 500 ms.
 */
@BookingServiceTest
@TestPropertySource(properties = {
        "rentporto.payment.charge-reservations=true",
        "rentporto.payment.provider.timeout=500ms",
        "rentporto.payment.simulated-provider.slow-response=3s"})
class DepositSettlementsTest {

    private static final long DEPOSIT = 100000;

    @Autowired
    private DepositHolds deposits;

    @Autowired
    private Payments payments;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @Test
    void chargesBelowTheDepositAreCapturedAndTheRestReleased() {
        Payment deposit = held("card_ok");

        deliver(deposit, 30000);

        String settled = awaitSettled(deposit);
        assertAmounts(settled, 30000, 70000, 0);
        assertThat(settlementsOf(deposit)).containsExactly("CAPTURE SUCCEEDED 30000 sim_cp_");
    }

    @Test
    void chargesAboveTheDepositCaptureItAllAndChargeTheDifferenceToTheSameCard() {
        Payment deposit = held("card_ok");

        deliver(deposit, 150000);

        assertAmounts(awaitSettled(deposit), 150000, 0, 0);
        assertThat(settlementsOf(deposit)).containsExactly(
                "CAPTURE SUCCEEDED 100000 sim_cp_", "EXTRA_CHARGE SUCCEEDED 50000 sim_ex_");
        assertThat(storedSettlementsOf(deposit)).extracting(Payment::paymentMethodId).containsOnly("card_ok");
    }

    @Test
    void aCardWithoutExtraChargesDeclinesTheDifferenceWhichIsStillOwed() {
        Payment deposit = held("card_no_extra");

        deliver(deposit, 150000);

        assertAmounts(awaitSettled(deposit), 100000, 0, 50000);
        assertThat(settlementsOf(deposit)).containsExactly(
                "CAPTURE SUCCEEDED 100000 sim_cp_", "EXTRA_CHARGE FAILED 50000 CARD_DECLINED");
    }

    @Test
    void nothingDueWhenTheAgreementIsDiscardedReleasesTheWholeDeposit() {
        Payment deposit = held("card_ok");

        deliver(deposit, 0);

        assertAmounts(awaitSettled(deposit), 0, DEPOSIT, 0);
        assertThat(settlementsOf(deposit)).containsExactly("CAPTURE SUCCEEDED 0 sim_cp_");
    }

    @Test
    void aDepositIsSettledOnceWhateverTheDeliveries() {
        Payment deposit = held("card_ok");
        EventEnvelope<SettleDeposit> message = message(deposit, 150000);

        send(message);
        send(message);
        awaitSettled(deposit);
        deliver(deposit, 150000);
        deliver(deposit, 20000);

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5)).until(() ->
                settledMessages(deposit).size() == 1);
        assertThat(settlementsOf(deposit)).containsExactly(
                "CAPTURE SUCCEEDED 100000 sim_cp_", "EXTRA_CHARGE SUCCEEDED 50000 sim_ex_");
    }

    @Test
    void aCaptureTheProviderDidNotAnswerIsSentAgainWhenTheRequestComesAgain() {
        Payment deposit = held("card_ok");
        CircuitBreaker breaker = circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("payment-provider");
        breaker.transitionToOpenState();
        try {
            deliver(deposit, 30000);

            await().atMost(Duration.ofSeconds(10)).until(() ->
                    settlementsOf(deposit).equals(List.of("CAPTURE FAILED 30000 PROVIDER_UNAVAILABLE")));
            assertThat(settledMessages(deposit)).isEmpty();
        } finally {
            breaker.transitionToClosedState();
        }

        deliver(deposit, 30000);

        assertAmounts(awaitSettled(deposit), 30000, 70000, 0);
        assertThat(settlementsOf(deposit)).containsExactly("CAPTURE SUCCEEDED 30000 sim_cp_");
    }

    @Test
    void aRequestForADepositNotHeldForTheRentalSettlesNothing() {
        Payment deposit = held("card_ok");

        send(envelope(new SettleDeposit(UUID.randomUUID(), deposit.id(), Money.ofCents(1000))));
        send(envelope(new SettleDeposit(deposit.rentalId(), UUID.randomUUID(), Money.ofCents(1000))));

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(5)).until(() ->
                settlementsOf(deposit).isEmpty() && settledMessages(deposit).isEmpty());
    }

    private void assertAmounts(String settled, long captured, long released, long outstanding) {
        assertThat((String) JsonPath.read(settled, "$.type")).isEqualTo("DepositSettled");
        assertThat(cents(settled, "captured")).isEqualTo(captured);
        assertThat(cents(settled, "released")).isEqualTo(released);
        assertThat(cents(settled, "outstanding")).isEqualTo(outstanding);
    }

    private static long cents(String message, String field) {
        return ((Number) JsonPath.read(message, "$.payload." + field + ".amountCents")).longValue();
    }

    private String awaitSettled(Payment deposit) {
        await().atMost(Duration.ofSeconds(10)).until(() -> settledMessages(deposit).size() == 1);
        String message = settledMessages(deposit).getFirst();
        assertThat((String) JsonPath.read(message, "$.payload.rentalId")).isEqualTo(deposit.rentalId().toString());
        assertThat((String) JsonPath.read(message, "$.payload.depositId")).isEqualTo(deposit.id().toString());
        return message;
    }

    private List<String> settledMessages(Payment deposit) {
        return messaging.outbox(RoutingKeys.DEPOSIT_SETTLED).stream()
                .filter(event -> event.contains(deposit.id().toString()))
                .toList();
    }

    private List<String> settlementsOf(Payment deposit) {
        return storedSettlementsOf(deposit).stream()
                .map(settlement -> settlement.type() + " " + settlement.status() + " " + settlement.amountCents() + " "
                        + (settlement.failureReason() != null
                                ? settlement.failureReason()
                                : settlement.providerReference().substring(0, 7)))
                .toList();
    }

    private List<Payment> storedSettlementsOf(Payment deposit) {
        return transaction.execute(status -> payments.lockSettlementsOf(deposit.id()));
    }

    private void deliver(Payment deposit, long amountDueCents) {
        send(message(deposit, amountDueCents));
    }

    private EventEnvelope<SettleDeposit> message(Payment deposit, long amountDueCents) {
        return envelope(new SettleDeposit(deposit.rentalId(), deposit.id(), Money.ofCents(amountDueCents)));
    }

    private static EventEnvelope<SettleDeposit> envelope(SettleDeposit command) {
        return new EventEnvelope<>(UUID.randomUUID(), SettleDeposit.class.getSimpleName(), 1, Instant.now(),
                command.rentalId().toString(), command);
    }

    private void send(EventEnvelope<SettleDeposit> message) {
        rabbit.convertAndSend("", CommandQueues.SETTLE_DEPOSIT, message);
        await().atMost(Duration.ofSeconds(15)).until(() ->
                messaging.handled(CommandQueues.SETTLE_DEPOSIT, message.eventId()));
    }

    private Payment held(String card) {
        Payment prepayment = Payment.prepayment(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 30000, card, Instant.now());
        transaction.executeWithoutResult(status -> {
            payments.addPrepaymentIfAbsent(prepayment);
            payments.lock(prepayment.id()).orElseThrow().succeed("sim_ch_" + UUID.randomUUID(), Instant.now());
        });
        UUID rental = UUID.randomUUID();
        return deposits.hold(rental, prepayment.reservationId(), DEPOSIT, "deposit-" + rental);
    }
}
