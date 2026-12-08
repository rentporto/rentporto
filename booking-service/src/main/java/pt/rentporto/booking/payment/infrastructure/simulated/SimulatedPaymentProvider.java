package pt.rentporto.booking.payment.infrastructure.simulated;

import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.port.PaymentProvider;

/**
 * Simulated payment provider, in the booking-service itself (ADR-29, ADR-41). The test card of the reservation
 * decides the answer of every operation, so each demonstration repeats the same way, with no network, accounts or
 * keys. It keeps no state.
 *
 * <table>
 *   <caption>Answers</caption>
 *   <tr><th>Card</th><th>Charge, deposit, capture, refund</th><th>Charge above the deposit</th></tr>
 *   <tr><td>{@code card_ok}</td><td>approved</td><td>approved</td></tr>
 *   <tr><td>{@code card_declined}</td><td>{@code CARD_DECLINED}</td><td>{@code CARD_DECLINED}</td></tr>
 *   <tr><td>{@code card_no_extra}</td><td>approved</td><td>{@code CARD_DECLINED}</td></tr>
 *   <tr><td>{@code card_slow}</td><td>no answer in time</td><td>no answer in time</td></tr>
 *   <tr><td>any other</td><td>{@code UNKNOWN_CARD}</td><td>{@code UNKNOWN_CARD}</td></tr>
 * </table>
 */
@Component
@EnableConfigurationProperties(SimulatedProviderProperties.class)
class SimulatedPaymentProvider implements PaymentProvider {

    private static final Logger LOG = LoggerFactory.getLogger(SimulatedPaymentProvider.class);

    private final Duration slowResponse;

    SimulatedPaymentProvider(SimulatedProviderProperties properties) {
        this.slowResponse = properties.slowResponse();
    }

    @Override
    public Outcome charge(String card, UUID reference, long amountCents) {
        return answer("charge", card, reference.toString(), positive(amountCents), "ch", false);
    }

    @Override
    public Outcome holdDeposit(String card, UUID reference, long amountCents) {
        return answer("deposit hold", card, reference.toString(), positive(amountCents), "dp", false);
    }

    @Override
    public Outcome capture(String card, String holdReference, long amountCents) {
        if (amountCents < 0) {
            throw new IllegalArgumentException("the amount captured cannot be negative, was " + amountCents);
        }
        return answer("capture", card, holdReference, amountCents, "cp", false);
    }

    @Override
    public Outcome chargeAboveDeposit(String card, UUID reference, long amountCents) {
        return answer("charge above the deposit", card, reference.toString(), positive(amountCents), "ex", true);
    }

    @Override
    public Outcome refund(String card, String paymentReference, long amountCents) {
        return answer("refund", card, paymentReference, positive(amountCents), "rf", false);
    }

    private Outcome answer(String operation, String card, String of, long amountCents, String prefix,
            boolean aboveDeposit) {
        TestCard testCard = TestCard.of(card);
        if (testCard == TestCard.SLOW) {
            waitTooLong(operation);
        }
        Outcome outcome = switch (testCard) {
            case OK -> Outcome.approved(reference(prefix));
            case NO_EXTRA -> aboveDeposit
                    ? Outcome.declined(DeclineReason.CARD_DECLINED)
                    : Outcome.approved(reference(prefix));
            case DECLINED -> Outcome.declined(DeclineReason.CARD_DECLINED);
            case UNKNOWN, SLOW -> Outcome.declined(DeclineReason.UNKNOWN_CARD);
        };
        LOG.info("Simulated {} of {} cents for {} with {}: {}", operation, amountCents, of, testCard,
                outcome.approved() ? "approved " + outcome.reference() : "declined " + outcome.declineReason());
        return outcome;
    }

    /**
     * Keeps the caller waiting longer than its timeout, then fails, as a provider that does not answer.
     */
    private void waitTooLong(String operation) {
        try {
            Thread.sleep(slowResponse);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        LOG.info("Simulated {} with card_slow: no answer after {}", operation, slowResponse);
        throw new PaymentProviderUnavailableException(operation);
    }

    private static long positive(long amountCents) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("the amount must be positive, was " + amountCents);
        }
        return amountCents;
    }

    private static String reference(String prefix) {
        return "sim_" + prefix + "_" + UUID.randomUUID();
    }
}
