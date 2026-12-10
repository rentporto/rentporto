package pt.rentporto.booking.payment.application.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.model.DepositSettlementRequested;
import pt.rentporto.booking.payment.application.port.PaymentMessages;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.payment.application.port.ProviderCalls;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentStatus;
import pt.rentporto.booking.payment.domain.model.PaymentType;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Settles the deposit of a returned rental (ADR-29, ADR-45), like the charge (ADR-42):
 * <ol>
 *   <li>in its own transaction, with the deposit locked, the capture of what is due up to the deposit, which releases
 *       the rest, and the charge of what is due above it are stored as {@code PENDING}, at most one of each per
 *       deposit;</li>
 *   <li>each is sent to the provider outside any transaction, through the bulkhead, the timeout and the circuit
 *       breaker, and its answer recorded in a new transaction;</li>
 *   <li>once both have their answer, the deposit is settled and {@code DepositSettled} goes to the outbox, once: what
 *       was captured and charged, what was released, and what is still owed if a charge was declined.</li>
 * </ol>
 * A request delivered again settles nothing more. A capture or charge the provider did not answer is sent again when
 * the request is delivered again: the failure is thrown, so the request stays incomplete in the event publication
 * registry.
 */
@Service
public class DepositSettlements {

    private static final Logger LOG = LoggerFactory.getLogger(DepositSettlements.class);

    private final Payments payments;
    private final PaymentProvider provider;
    private final ProviderCalls calls;
    private final PaymentMessages messages;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DepositSettlements(Payments payments, PaymentProvider provider, ProviderCalls calls, PaymentMessages messages,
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
     * Settles a deposit once. A capture or a charge still pending from another delivery is left to it; the deposit
     * is settled by whichever records the last answer.
     *
     * @param request the settlement request
     * @throws PaymentProviderUnavailableException if the provider did not answer the capture or the charge; it is
     *                                             sent again if the request is delivered again
     */
    public void settle(DepositSettlementRequested request) {
        List<Send> sends = transaction.execute(status -> claim(request));
        if (sends == null) {
            return;
        }
        boolean unanswered = false;
        for (Send send : sends) {
            PaymentProvider.Outcome outcome;
            try {
                outcome = calls.call(send.operation(), () -> send.type() == PaymentType.CAPTURE
                        ? provider.capture(send.card(), send.holdReference(), send.amountCents())
                        : provider.chargeAboveDeposit(send.card(), request.rentalId(), send.amountCents()));
            } catch (PaymentProviderUnavailableException e) {
                outcome = null;
                unanswered = true;
            }
            PaymentProvider.Outcome answer = outcome;
            transaction.executeWithoutResult(status -> record(send.paymentId(), answer));
        }
        transaction.executeWithoutResult(status -> complete(request.depositId()));
        if (unanswered) {
            throw new PaymentProviderUnavailableException("deposit settlement");
        }
    }

    private List<Send> claim(DepositSettlementRequested request) {
        Payment deposit = payments.lock(request.depositId())
                .filter(payment -> payment.type() == PaymentType.DEPOSIT)
                .filter(payment -> request.rentalId().equals(payment.rentalId()))
                .orElse(null);
        if (deposit == null || deposit.status() != PaymentStatus.SUCCEEDED) {
            LOG.error("Settlement of the deposit {} of the rental {} ignored: it is not a deposit held for it",
                    request.depositId(), request.rentalId());
            return null;
        }
        if (deposit.settledAt() != null) {
            LOG.info("The deposit {} was already settled; the request is ignored", deposit.id());
            return null;
        }
        if (request.amountDueCents() < 0) {
            LOG.error("Settlement of the deposit {} ignored: the amount due is negative", deposit.id());
            return null;
        }
        long captured = Math.min(request.amountDueCents(), deposit.amountCents());
        long above = request.amountDueCents() - captured;
        payments.addSettlementIfAbsent(Payment.capture(UUID.randomUUID(), deposit, captured, clock.instant()));
        if (above > 0) {
            payments.addSettlementIfAbsent(Payment.extraCharge(UUID.randomUUID(), deposit, above, clock.instant()));
        }
        return payments.lockSettlementsOf(deposit.id()).stream()
                .filter(payment -> (payment.status() == PaymentStatus.PENDING && payment.attemptedAt() == null)
                        || payment.retry())
                .map(payment -> {
                    payment.markAttempted(clock.instant());
                    return Send.of(payment, deposit);
                })
                .toList();
    }

    private void record(UUID paymentId, PaymentProvider.Outcome outcome) {
        Payment payment = payments.lock(paymentId).orElseThrow();
        if (outcome != null && outcome.approved()) {
            payment.succeed(outcome.reference(), clock.instant());
            return;
        }
        String reason = outcome == null ? Payment.PROVIDER_UNAVAILABLE : outcome.declineReason().name();
        if (payment.fail(reason, clock.instant())) {
            LOG.warn("{} {} of the deposit {} failed: {}", payment.type(), payment.id(), payment.settles(), reason);
        }
    }

    private void complete(UUID depositId) {
        Payment deposit = payments.lock(depositId).orElseThrow();
        List<Payment> settlements = payments.lockSettlementsOf(depositId);
        if (!settlements.stream().allMatch(Payment::answered) || !deposit.markSettled(clock.instant())) {
            return;
        }
        long captured = 0;
        long released = 0;
        long outstanding = 0;
        for (Payment payment : settlements) {
            boolean approved = payment.status() == PaymentStatus.SUCCEEDED;
            if (approved) {
                captured += payment.amountCents();
            } else {
                outstanding += payment.amountCents();
            }
            if (payment.type() == PaymentType.CAPTURE) {
                released += approved ? payment.releasedCents() : deposit.amountCents();
            }
        }
        messages.depositSettled(deposit, captured, released, outstanding);
    }

    /**
     * A capture or a charge this request sends to the provider.
     */
    private record Send(UUID paymentId, PaymentType type, String card, String holdReference, long amountCents) {

        static Send of(Payment payment, Payment deposit) {
            return new Send(payment.id(), payment.type(), payment.paymentMethodId(), deposit.providerReference(),
                    payment.amountCents());
        }

        String operation() {
            return type == PaymentType.CAPTURE ? "capture" : "charge above the deposit";
        }
    }
}
