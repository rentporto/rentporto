package pt.rentporto.booking.payment.infrastructure.simulated;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.payment.application.port.PaymentProvider.DeclineReason;
import pt.rentporto.booking.payment.application.port.PaymentProvider.Outcome;

/**
 * The simulated provider answers every operation as the table of ADR-29 says for the card of the reservation.
 */
class SimulatedPaymentProviderTest {

    private static final Duration SLOW = Duration.ofMillis(200);
    private static final UUID RESERVATION = UUID.randomUUID();

    private final PaymentProvider provider = new SimulatedPaymentProvider(new SimulatedProviderProperties(SLOW));

    /**
     * Each operation, run with a card.
     */
    private enum Operation {
        CHARGE("ch"), DEPOSIT_HOLD("dp"), CAPTURE("cp"), CHARGE_ABOVE_DEPOSIT("ex"), REFUND("rf");

        private final String prefix;

        Operation(String prefix) {
            this.prefix = prefix;
        }

        Function<String, Outcome> on(PaymentProvider provider) {
            return switch (this) {
                case CHARGE -> card -> provider.charge(card, RESERVATION, 30000);
                case DEPOSIT_HOLD -> card -> provider.holdDeposit(card, RESERVATION, 60000);
                case CAPTURE -> card -> provider.capture(card, "sim_dp_1", 12000);
                case CHARGE_ABOVE_DEPOSIT -> card -> provider.chargeAboveDeposit(card, RESERVATION, 5000);
                case REFUND -> card -> provider.refund(card, "sim_ch_1", 10000);
            };
        }
    }

    static Stream<Arguments> answers() {
        return Stream.of(Operation.values()).flatMap(operation -> Stream.of(
                Arguments.of(operation, "card_ok", null),
                Arguments.of(operation, "card_declined", DeclineReason.CARD_DECLINED),
                Arguments.of(operation, "card_no_extra",
                        operation == Operation.CHARGE_ABOVE_DEPOSIT ? DeclineReason.CARD_DECLINED : null),
                Arguments.of(operation, "pm_card_visa", DeclineReason.UNKNOWN_CARD),
                Arguments.of(operation, "", DeclineReason.UNKNOWN_CARD),
                Arguments.of(operation, null, DeclineReason.UNKNOWN_CARD)));
    }

    @ParameterizedTest(name = "{0} with {1}")
    @MethodSource("answers")
    void eachCardAnswersEachOperationAsTheTableOfAdr29Says(Operation operation, String card, DeclineReason reason) {
        Outcome outcome = operation.on(provider).apply(card);

        if (reason == null) {
            assertThat(outcome.approved()).isTrue();
            assertThat(outcome.reference()).startsWith("sim_" + operation.prefix + "_");
            assertThat(outcome.declineReason()).isNull();
        } else {
            assertThat(outcome.approved()).isFalse();
            assertThat(outcome.reference()).isNull();
            assertThat(outcome.declineReason()).isEqualTo(reason);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("operations")
    void theSlowCardKeepsTheCallerWaitingAndThenFailsAsUnavailable(Operation operation) {
        long started = System.nanoTime();

        assertThatThrownBy(() -> operation.on(provider).apply("card_slow"))
                .isInstanceOf(PaymentProviderUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "PROVIDER_UNAVAILABLE");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(SLOW);
    }

    static Stream<Operation> operations() {
        return Stream.of(Operation.values());
    }

    @Test
    void everyApprovedOperationHasItsOwnReference() {
        assertThat(provider.charge("card_ok", RESERVATION, 30000).reference())
                .isNotEqualTo(provider.charge("card_ok", RESERVATION, 30000).reference());
    }

    @Test
    void theAmountsMustMakeSense() {
        assertThatThrownBy(() -> provider.charge("card_ok", RESERVATION, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.refund("card_ok", "sim_ch_1", -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.capture("card_ok", "sim_dp_1", -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(provider.capture("card_ok", "sim_dp_1", 0).approved()).isTrue();
    }

    @Test
    void anOutcomeIsEitherApprovedWithAReferenceOrDeclinedWithAReason() {
        assertThatThrownBy(() -> new Outcome(true, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Outcome(false, "sim_ch_1", DeclineReason.CARD_DECLINED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Outcome(true, "sim_ch_1", DeclineReason.CARD_DECLINED))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
