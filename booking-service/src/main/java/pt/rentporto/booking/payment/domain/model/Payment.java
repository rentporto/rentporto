package pt.rentporto.booking.payment.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * A payment of a reservation with the payment provider (ADR-29, ADR-42, ADR-43): its prepayment, or the refund of
 * it. It is recorded as {@code PENDING} before the provider is called, and ends {@code SUCCEEDED} or {@code FAILED}
 * once, with the answer; a refund the provider did not answer can be sent again.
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
     * Sends a refund to the provider again, after the provider did not answer the last time.
     *
     * @return {@code true} if it is pending again; {@code false} if it is not a refund left unanswered
     */
    public boolean retry() {
        if (type != PaymentType.REFUND || status != PaymentStatus.FAILED
                || !PROVIDER_UNAVAILABLE.equals(failureReason)) {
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
}
