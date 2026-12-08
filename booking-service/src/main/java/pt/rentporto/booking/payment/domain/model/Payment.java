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
 * A payment of a reservation with the payment provider (ADR-29, ADR-42). It is recorded as {@code PENDING} before the
 * provider is called, and ends {@code SUCCEEDED} or {@code FAILED} once, with the answer.
 */
@Entity
@Table(name = "payments", schema = "payment")
public class Payment {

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
}
