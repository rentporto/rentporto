package pt.rentporto.booking.payment.application.service;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;
import pt.rentporto.booking.payment.application.model.event.PaymentCompleted;
import pt.rentporto.booking.payment.application.model.event.PaymentFailed;
import pt.rentporto.booking.payment.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.payment.application.port.PaymentMessages;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.payment.application.port.ProviderCalls;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Charges the prepayment of a reservation, the {@code ChargePayment} of the saga (ADR-06, ADR-29, ADR-42):
 * <ol>
 *   <li>the payment is stored as {@code PENDING}, at most one per reservation, in its own transaction;</li>
 *   <li>the provider is called outside any transaction, through the bulkhead, the timeout and the circuit breaker;</li>
 *   <li>in a new transaction the payment becomes {@code SUCCEEDED} and {@code PaymentCompleted} is published, or
 *       {@code FAILED} and {@code PaymentFailed} is published, also on RabbitMQ.</li>
 * </ol>
 * A request delivered again finds the payment already stored and charges nothing.
 */
@Service
public class PrepaymentCharging {

    /** Reason of a payment the provider did not answer. */
    static final String PROVIDER_UNAVAILABLE = "PROVIDER_UNAVAILABLE";

    private static final Logger LOG = LoggerFactory.getLogger(PrepaymentCharging.class);

    private final Payments payments;
    private final PaymentProvider provider;
    private final ProviderCalls calls;
    private final PaymentMessages messages;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PrepaymentCharging(Payments payments, PaymentProvider provider, ProviderCalls calls, PaymentMessages messages,
            ApplicationEventPublisher events, PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.provider = provider;
        this.calls = calls;
        this.messages = messages;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /**
     * Charges a reservation once.
     *
     * @param request the charge request of the reservation
     */
    public void charge(ReservationPaymentRequested request) {
        Payment payment = Payment.prepayment(UUID.randomUUID(), request.reservationId(), request.customerId(),
                request.amountCents(), request.paymentMethodId(), clock.instant());
        if (!Boolean.TRUE.equals(transaction.execute(status -> payments.addPrepaymentIfAbsent(payment)))) {
            LOG.info("The reservation {} was already charged; the request is ignored", request.reservationId());
            return;
        }
        PaymentProvider.Outcome outcome;
        try {
            outcome = calls.call("charge", () ->
                    provider.charge(payment.paymentMethodId(), payment.reservationId(), payment.amountCents()));
        } catch (PaymentProviderUnavailableException e) {
            outcome = null;
        }
        PaymentProvider.Outcome answer = outcome;
        transaction.executeWithoutResult(status -> record(payment.id(), answer));
    }

    private void record(UUID paymentId, PaymentProvider.Outcome outcome) {
        Payment payment = payments.lock(paymentId).orElseThrow();
        if (outcome != null && outcome.approved()) {
            if (payment.succeed(outcome.reference(), clock.instant())) {
                events.publishEvent(new PaymentCompleted(payment.id(), payment.reservationId(), payment.amountCents()));
            }
            return;
        }
        String reason = outcome == null ? PROVIDER_UNAVAILABLE : outcome.declineReason().name();
        if (payment.fail(reason, clock.instant())) {
            events.publishEvent(new PaymentFailed(payment.id(), payment.reservationId(), reason));
            messages.failed(payment);
        }
    }
}
