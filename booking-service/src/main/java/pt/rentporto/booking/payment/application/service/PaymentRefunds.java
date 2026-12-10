package pt.rentporto.booking.payment.application.service;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.model.event.RefundPayment;
import pt.rentporto.booking.payment.application.port.PaymentMessages;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.payment.application.port.ProviderCalls;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentStatus;
import pt.rentporto.booking.payment.domain.model.PaymentType;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Refunds a prepayment, fully or in part, when a reservation is cancelled, is a no-show or was paid after it
 * expired (ADR-29, ADR-43), like the charge (ADR-42):
 * <ol>
 *   <li>the refund is stored as {@code PENDING}, at most one per prepayment, in its own transaction;</li>
 *   <li>the provider is called outside any transaction, through the bulkhead, the timeout and the circuit breaker;</li>
 *   <li>in a new transaction the refund becomes {@code SUCCEEDED} and {@code PaymentRefunded} goes to the outbox, or
 *       {@code FAILED}.</li>
 * </ol>
 * A request delivered again refunds nothing more. A refund the provider did not answer is sent again when the request
 * is delivered again: the failure is thrown, so the request stays incomplete in the event publication registry.
 */
@Service
public class PaymentRefunds {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentRefunds.class);

    private final Payments payments;
    private final PaymentProvider provider;
    private final ProviderCalls calls;
    private final PaymentMessages messages;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PaymentRefunds(Payments payments, PaymentProvider provider, ProviderCalls calls, PaymentMessages messages,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.provider = provider;
        this.calls = calls;
        this.messages = messages;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * Refunds a prepayment once.
     *
     * @param request the refund request
     * @throws PaymentProviderUnavailableException if the provider did not answer; the refund is then {@code FAILED}
     *                                             and is sent again if the request is delivered again
     */
    public void refund(RefundPayment request) {
        Optional<Claim> claimed = transaction.execute(status -> claim(request));
        if (claimed == null || claimed.isEmpty()) {
            return;
        }
        Claim claim = claimed.get();
        PaymentProvider.Outcome outcome;
        try {
            outcome = calls.call("refund", () ->
                    provider.refund(claim.card(), claim.paymentReference(), claim.amountCents()));
        } catch (PaymentProviderUnavailableException e) {
            outcome = null;
        }
        PaymentProvider.Outcome answer = outcome;
        transaction.executeWithoutResult(status -> record(claim.refundId(), answer));
        if (answer == null) {
            throw new PaymentProviderUnavailableException("refund");
        }
    }

    private Optional<Claim> claim(RefundPayment request) {
        Optional<Payment> found = request.paymentId() != null
                ? payments.withId(request.paymentId())
                : payments.prepaymentOf(request.reservationId());
        Payment prepayment = found
                .filter(payment -> payment.type() == PaymentType.PREPAYMENT)
                .filter(payment -> payment.reservationId().equals(request.reservationId()))
                .orElse(null);
        if (prepayment == null || prepayment.status() != PaymentStatus.SUCCEEDED) {
            LOG.warn("Refund of {} cents for the reservation {} ignored: it has no prepayment that succeeded",
                    request.amountCents(), request.reservationId());
            return Optional.empty();
        }
        if (request.amountCents() <= 0 || request.amountCents() > prepayment.amountCents()) {
            LOG.error("Refund of {} cents for the reservation {} ignored: the prepayment was {} cents",
                    request.amountCents(), request.reservationId(), prepayment.amountCents());
            return Optional.empty();
        }
        Payment refund = Payment.refund(
                UUID.randomUUID(), prepayment, request.amountCents(), request.reason(), clock.instant());
        if (payments.addRefundIfAbsent(refund)) {
            return Optional.of(Claim.of(refund, prepayment));
        }
        Payment existing = payments.lockRefundOf(prepayment.id()).orElseThrow();
        if (existing.retry()) {
            LOG.info("Refund {} of the reservation {} sent again", existing.id(), request.reservationId());
            return Optional.of(Claim.of(existing, prepayment));
        }
        LOG.info("The prepayment of the reservation {} was already refunded; the request is ignored",
                request.reservationId());
        return Optional.empty();
    }

    private void record(UUID refundId, PaymentProvider.Outcome outcome) {
        Payment refund = payments.lock(refundId).orElseThrow();
        if (outcome != null && outcome.approved()) {
            if (refund.succeed(outcome.reference(), clock.instant())) {
                messages.refunded(refund);
            }
            return;
        }
        String reason = outcome == null ? Payment.PROVIDER_UNAVAILABLE : outcome.declineReason().name();
        if (refund.fail(reason, clock.instant())) {
            LOG.warn("Refund {} of the reservation {} failed: {}", refund.id(), refund.reservationId(), reason);
        }
    }

    /**
     * A refund this request sends to the provider.
     */
    private record Claim(UUID refundId, String card, String paymentReference, long amountCents) {

        static Claim of(Payment refund, Payment prepayment) {
            return new Claim(refund.id(), refund.paymentMethodId(), prepayment.providerReference(),
                    refund.amountCents());
        }
    }
}
