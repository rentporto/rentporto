package pt.rentporto.booking.payment.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * A payment of a reservation with the payment provider (ADR-29, ADR-42 to ADR-45): its prepayment, the refund of
 * it, the security deposit held at pick-up, or the capture of the deposit and the charge above it at the return. It
 * is recorded as {@code PENDING} before the provider is called, and ends {@code SUCCEEDED} or {@code FAILED} once,
 * with the answer; a refund, a capture or a charge the provider did not answer, and a deposit the agent asks for
 * again, can be sent again.
 */
@Entity
@Table(name = "payments", schema = "payment")
public class Payment {

    /** Reason of a payment the provider did not answer. */
    public static final String PROVIDER_UNAVAILABLE = "PROVIDER_UNAVAILABLE";

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "reservation_id", nullable = false, updatable = false)
    private UUID reservationId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private PaymentType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PaymentStatus status;

    @Column(name = "amount_cents", nullable = false, updatable = false)
    private long amountCents;

    @Column(name = "payment_method_id", nullable = false, updatable = false)
    private String paymentMethodId;

    @Column(name = "provider_reference")
    private String providerReference;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "refund_of", updatable = false)
    private UUID refundOf;

    @Column(name = "refund_reason", updatable = false)
    private String refundReason;

    @Column(name = "rental_id", updatable = false)
    private UUID rentalId;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "attempted_at")
    private Instant attemptedAt;

    @Column(name = "settles", updatable = false)
    private UUID settles;

    @Column(name = "released_cents", updatable = false)
    private Long releasedCents;

    @Column(name = "settled_at")
    private Instant settledAt;

    protected Payment() {
    }

    /**
     * The prepayment of a reservation, about to be charged.
     *
     * @param id              payment identifier
     * @param reservationId   reservation charged
     * @param customerId      customer who booked
     * @param amountCents     total of the reservation, in cents
     * @param paymentMethodId test card of the reservation
     * @param now             current instant
     * @return the payment, {@code PENDING}
     */
    public static Payment prepayment(
            UUID id, UUID reservationId, UUID customerId, long amountCents, String paymentMethodId, Instant now) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("a prepayment must be positive, was " + amountCents);
        }
        Payment payment = new Payment();
        payment.id = Objects.requireNonNull(id, "id");
        payment.reservationId = Objects.requireNonNull(reservationId, "reservationId");
        payment.customerId = Objects.requireNonNull(customerId, "customerId");
        payment.type = PaymentType.PREPAYMENT;
        payment.status = PaymentStatus.PENDING;
        payment.amountCents = amountCents;
        payment.paymentMethodId = Objects.requireNonNull(paymentMethodId, "paymentMethodId");
        payment.createdAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return payment;
    }

    /**
     * The refund of a prepayment, about to be sent to the provider, to the card that paid it.
     *
     * @param id          refund identifier
     * @param prepayment  prepayment given back; it must have succeeded
     * @param amountCents amount refunded, in cents, at most the prepayment
     * @param reason      why, e.g. {@code RESERVATION_CANCELLED}
     * @param now         current instant
     * @return the refund, {@code PENDING}
     * @throws IllegalArgumentException if the prepayment did not succeed or the amount is not within it
     */
    public static Payment refund(UUID id, Payment prepayment, long amountCents, String reason, Instant now) {
        if (prepayment.type != PaymentType.PREPAYMENT || prepayment.status != PaymentStatus.SUCCEEDED) {
            throw new IllegalArgumentException(
                    "only a prepayment that succeeded can be refunded, not " + prepayment.id);
        }
        if (amountCents <= 0 || amountCents > prepayment.amountCents) {
            throw new IllegalArgumentException("a refund must be within the " + prepayment.amountCents
                    + " cents of the prepayment, was " + amountCents);
        }
        Payment refund = new Payment();
        refund.id = Objects.requireNonNull(id, "id");
        refund.reservationId = prepayment.reservationId;
        refund.customerId = prepayment.customerId;
        refund.type = PaymentType.REFUND;
        refund.status = PaymentStatus.PENDING;
        refund.amountCents = amountCents;
        refund.paymentMethodId = prepayment.paymentMethodId;
        refund.refundOf = prepayment.id;
        refund.refundReason = Objects.requireNonNull(reason, "reason");
        refund.createdAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return refund;
    }

    /**
     * The security deposit of a rental, about to be held on the card of the prepayment of its reservation.
     *
     * @param id             deposit identifier
     * @param prepayment     prepayment of the reservation; it must have succeeded
     * @param rentalId       rental whose vehicle is picked up
     * @param amountCents    amount held, in cents
     * @param idempotencyKey key that makes a repeated request get this deposit; {@code null} for none
     * @param now            current instant
     * @return the deposit, {@code PENDING}
     * @throws IllegalArgumentException if the prepayment did not succeed or the amount is not positive
     */
    public static Payment deposit(
            UUID id, Payment prepayment, UUID rentalId, long amountCents, String idempotencyKey, Instant now) {
        if (prepayment.type != PaymentType.PREPAYMENT || prepayment.status != PaymentStatus.SUCCEEDED) {
            throw new IllegalArgumentException(
                    "a deposit needs a prepayment that succeeded, not " + prepayment.id);
        }
        if (amountCents <= 0) {
            throw new IllegalArgumentException("a deposit must be positive, was " + amountCents);
        }
        Payment deposit = new Payment();
        deposit.id = Objects.requireNonNull(id, "id");
        deposit.reservationId = prepayment.reservationId;
        deposit.customerId = prepayment.customerId;
        deposit.type = PaymentType.DEPOSIT;
        deposit.status = PaymentStatus.PENDING;
        deposit.amountCents = amountCents;
        deposit.paymentMethodId = prepayment.paymentMethodId;
        deposit.rentalId = Objects.requireNonNull(rentalId, "rentalId");
        deposit.idempotencyKey = idempotencyKey;
        deposit.createdAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        deposit.attemptedAt = deposit.createdAt;
        return deposit;
    }

    /**
     * Sends a deposit to the provider again, when the agent asks again: after it was declined or got no answer, or
     * when it is still pending long after its call must have ended, because the service stopped during the call.
     *
     * @param now          current instant
     * @param abandonedAfter how long a call may take; a deposit pending for longer was abandoned
     * @return {@code true} if it is pending again; {@code false} if it is held, or still waiting for the provider
     */
    public boolean retryDeposit(Instant now, Duration abandonedAfter) {
        if (type != PaymentType.DEPOSIT) {
            return false;
        }
        boolean abandoned = status == PaymentStatus.PENDING && attemptedAt.plus(abandonedAfter).isBefore(now);
        if (status != PaymentStatus.FAILED && !abandoned) {
            return false;
        }
        status = PaymentStatus.PENDING;
        failureReason = null;
        completedAt = null;
        attemptedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * The capture of what is due from a deposit held; the rest of the deposit is released.
     *
     * @param id          capture identifier
     * @param deposit     deposit settled; it must be held
     * @param amountCents amount captured, in cents, from zero, which releases the whole deposit, to the deposit
     * @param now         current instant
     * @return the capture, {@code PENDING}
     * @throws IllegalArgumentException if the deposit is not held or the amount is not within it
     */
    public static Payment capture(UUID id, Payment deposit, long amountCents, Instant now) {
        requireHeld(deposit);
        if (amountCents < 0 || amountCents > deposit.amountCents) {
            throw new IllegalArgumentException("a capture must be within the " + deposit.amountCents
                    + " cents of the deposit, was " + amountCents);
        }
        Payment capture = settling(id, deposit, PaymentType.CAPTURE, amountCents, now);
        capture.releasedCents = deposit.amountCents - amountCents;
        return capture;
    }

    /**
     * The charge of what is due above a deposit held, to the same card.
     *
     * @param id          charge identifier
     * @param deposit     deposit settled; it must be held
     * @param amountCents amount charged above the deposit, in cents
     * @param now         current instant
     * @return the charge, {@code PENDING}
     * @throws IllegalArgumentException if the deposit is not held or the amount is not positive
     */
    public static Payment extraCharge(UUID id, Payment deposit, long amountCents, Instant now) {
        requireHeld(deposit);
        if (amountCents <= 0) {
            throw new IllegalArgumentException("a charge above the deposit must be positive, was " + amountCents);
        }
        return settling(id, deposit, PaymentType.EXTRA_CHARGE, amountCents, now);
    }

    private static void requireHeld(Payment deposit) {
        if (deposit.type != PaymentType.DEPOSIT || deposit.status != PaymentStatus.SUCCEEDED) {
            throw new IllegalArgumentException("only a deposit held can be settled, not " + deposit.id);
        }
    }

    private static Payment settling(UUID id, Payment deposit, PaymentType type, long amountCents, Instant now) {
        Payment payment = new Payment();
        payment.id = Objects.requireNonNull(id, "id");
        payment.reservationId = deposit.reservationId;
        payment.customerId = deposit.customerId;
        payment.type = type;
        payment.status = PaymentStatus.PENDING;
        payment.amountCents = amountCents;
        payment.paymentMethodId = deposit.paymentMethodId;
        payment.rentalId = deposit.rentalId;
        payment.settles = deposit.id;
        payment.createdAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return payment;
    }

    /**
     * Records that the payment is being sent to the provider now.
     *
     * @param now current instant
     */
    public void markAttempted(Instant now) {
        attemptedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Records that a deposit held was settled, once its capture and any charge above it got their answer.
     *
     * @param now current instant
     * @return {@code true} if it was settled now; {@code false} if it is not a deposit held or was already settled
     */
    public boolean markSettled(Instant now) {
        if (type != PaymentType.DEPOSIT || status != PaymentStatus.SUCCEEDED || settledAt != null) {
            return false;
        }
        settledAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * Whether the provider gave this payment its answer: approved, or declined; not pending, nor left unanswered.
     *
     * @return {@code true} if it has its final answer
     */
    public boolean answered() {
        return status == PaymentStatus.SUCCEEDED
                || status == PaymentStatus.FAILED && !PROVIDER_UNAVAILABLE.equals(failureReason);
    }

    /**
     * Sends a refund, a capture or a charge above the deposit to the provider again, after the provider did not
     * answer the last time.
     *
     * @return {@code true} if it is pending again; {@code false} if it is not one of them left unanswered
     */
    public boolean retry() {
        boolean retried = type == PaymentType.REFUND || type == PaymentType.CAPTURE
                || type == PaymentType.EXTRA_CHARGE;
        if (!retried || status != PaymentStatus.FAILED || !PROVIDER_UNAVAILABLE.equals(failureReason)) {
            return false;
        }
        status = PaymentStatus.PENDING;
        failureReason = null;
        completedAt = null;
        return true;
    }

    /**
     * Records that the provider approved the payment.
     *
     * @param reference reference of the operation at the provider
     * @param now       current instant
     * @return {@code true} if it succeeded now; {@code false} if it already had an answer
     */
    public boolean succeed(String reference, Instant now) {
        if (status != PaymentStatus.PENDING) {
            return false;
        }
        status = PaymentStatus.SUCCEEDED;
        providerReference = Objects.requireNonNull(reference, "reference");
        completedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * Records that the provider declined the payment, or did not answer.
     *
     * @param reason why, e.g. {@code CARD_DECLINED} or {@code PROVIDER_UNAVAILABLE}
     * @param now    current instant
     * @return {@code true} if it failed now; {@code false} if it already had an answer
     */
    public boolean fail(String reason, Instant now) {
        if (status != PaymentStatus.PENDING) {
            return false;
        }
        status = PaymentStatus.FAILED;
        failureReason = Objects.requireNonNull(reason, "reason");
        completedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    public UUID id() {
        return id;
    }

    public UUID reservationId() {
        return reservationId;
    }

    public UUID customerId() {
        return customerId;
    }

    public PaymentType type() {
        return type;
    }

    public PaymentStatus status() {
        return status;
    }

    public long amountCents() {
        return amountCents;
    }

    public String paymentMethodId() {
        return paymentMethodId;
    }

    public String providerReference() {
        return providerReference;
    }

    public String failureReason() {
        return failureReason;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant completedAt() {
        return completedAt;
    }

    public UUID refundOf() {
        return refundOf;
    }

    public String refundReason() {
        return refundReason;
    }

    public UUID rentalId() {
        return rentalId;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public Instant attemptedAt() {
        return attemptedAt;
    }

    public UUID settles() {
        return settles;
    }

    public long releasedCents() {
        return releasedCents == null ? 0 : releasedCents;
    }

    public Instant settledAt() {
        return settledAt;
    }
}
