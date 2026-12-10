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
import pt.rentporto.booking.payment.application.exception.DepositAmountInvalidException;
import pt.rentporto.booking.payment.application.exception.DepositDeclinedException;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.exception.ReservationNotPaidException;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.payment.application.port.ProviderCalls;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentStatus;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Holds the security deposit of a rental on the card of its reservation, while the customer waits at the counter
 * (ADR-29, ADR-44), like the charge (ADR-42):
 * <ol>
 *   <li>the deposit is stored as {@code PENDING}, at most one per idempotency key of the reservation, in its own
 *       transaction;</li>
 *   <li>the provider is called outside any transaction, through the bulkhead, the timeout and the circuit breaker;</li>
 *   <li>in a new transaction the deposit becomes {@code SUCCEEDED}, held, or {@code FAILED}.</li>
 * </ol>
 * A request repeated with the same key gets the deposit held; a deposit declined, not answered, or abandoned when the
 * service stopped during the call, is sent again.
 */
@Service
public class DepositHolds {

    private static final Logger LOG = LoggerFactory.getLogger(DepositHolds.class);

    private final Payments payments;
    private final PaymentProvider provider;
    private final ProviderCalls calls;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DepositHolds(Payments payments, PaymentProvider provider, ProviderCalls calls,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.provider = provider;
        this.calls = calls;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * Holds a deposit, without debiting it.
     *
     * @param rentalId       rental whose vehicle is picked up
     * @param reservationId  reservation paid in advance; its card is used
     * @param amountCents    amount to hold, in cents
     * @param idempotencyKey key that makes a repeated request get the same deposit; {@code null} for none
     * @return the deposit, {@code SUCCEEDED}
     * @throws DepositAmountInvalidException       if the amount is not positive
     * @throws ReservationNotPaidException         if the prepayment of the reservation did not succeed or was refunded
     * @throws DepositDeclinedException            if the card declined it
     * @throws PaymentProviderUnavailableException if the provider did not answer, or a request with the same key is
     *                                             still waiting for it; the agent can try again
     */
    public Payment hold(UUID rentalId, UUID reservationId, long amountCents, String idempotencyKey) {
        if (amountCents <= 0) {
            throw new DepositAmountInvalidException(amountCents);
        }
        Attempt attempt = transaction.execute(status -> claim(rentalId, reservationId, amountCents, idempotencyKey));
        if (attempt.held() != null) {
            return attempt.held();
        }
        Payment deposit = attempt.toSend();
        PaymentProvider.Outcome outcome;
        try {
            outcome = calls.call("deposit hold", () ->
                    provider.holdDeposit(deposit.paymentMethodId(), reservationId, deposit.amountCents()));
        } catch (PaymentProviderUnavailableException e) {
            outcome = null;
        }
        PaymentProvider.Outcome answer = outcome;
        Payment recorded = transaction.execute(status -> record(deposit.id(), answer));
        if (recorded.status() == PaymentStatus.SUCCEEDED) {
            return recorded;
        }
        if (Payment.PROVIDER_UNAVAILABLE.equals(recorded.failureReason())) {
            throw new PaymentProviderUnavailableException("deposit hold");
        }
        throw new DepositDeclinedException(reservationId);
    }

    private Attempt claim(UUID rentalId, UUID reservationId, long amountCents, String idempotencyKey) {
        Payment prepayment = payments.prepaymentOf(reservationId)
                .filter(payment -> payment.status() == PaymentStatus.SUCCEEDED)
                .filter(payment -> payments.lockRefundOf(payment.id()).isEmpty())
                .orElseThrow(() -> new ReservationNotPaidException(reservationId));
        Payment deposit = Payment.deposit(
                UUID.randomUUID(), prepayment, rentalId, amountCents, idempotencyKey, clock.instant());
        if (payments.addDepositIfAbsent(deposit)) {
            return Attempt.send(deposit);
        }
        Payment existing = payments.lockDeposit(reservationId, idempotencyKey).orElseThrow();
        if (existing.status() == PaymentStatus.SUCCEEDED) {
            return Attempt.alreadyHeld(existing);
        }
        if (existing.retryDeposit(clock.instant(), calls.timeout())) {
            LOG.info("Deposit {} of the rental {} sent again", existing.id(), existing.rentalId());
            return Attempt.send(existing);
        }
        LOG.warn("Deposit {} of the rental {} is still waiting for the provider", existing.id(), existing.rentalId());
        throw new PaymentProviderUnavailableException("deposit hold");
    }

    private Payment record(UUID depositId, PaymentProvider.Outcome outcome) {
        Payment deposit = payments.lock(depositId).orElseThrow();
        if (outcome != null && outcome.approved()) {
            deposit.succeed(outcome.reference(), clock.instant());
            return deposit;
        }
        String reason = outcome == null ? Payment.PROVIDER_UNAVAILABLE : outcome.declineReason().name();
        if (deposit.fail(reason, clock.instant())) {
            LOG.warn("Deposit {} of the rental {} failed: {}", deposit.id(), deposit.rentalId(), reason);
        }
        return deposit;
    }

    /**
     * What a request does: send a deposit to the provider, or return the one already held.
     */
    private record Attempt(Payment toSend, Payment held) {

        static Attempt send(Payment deposit) {
            return new Attempt(deposit, null);
        }

        static Attempt alreadyHeld(Payment deposit) {
            return new Attempt(null, deposit);
        }
    }
}
