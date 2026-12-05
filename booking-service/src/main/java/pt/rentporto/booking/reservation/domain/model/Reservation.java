package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import pt.rentporto.booking.reservation.domain.exception.BeyondBookingHorizonException;
import pt.rentporto.booking.reservation.domain.exception.ReservationNotCancellableException;

/**
 * Commitment to deliver a vehicle of a category at a station for a period (ADR-10). Its state is the state of the
 * booking saga (ADR-06); while it holds capacity, it takes up its pick-up station on every day of the period. A
 * one-way reservation takes up its pick-up station from the day of the pick-up with no end: its occupation stays open
 * until the vehicle is returned and the Fleet has published the new capacity of the station (ADR-35). The contract
 * terms are those of the immutable quote it booked (ADR-09, ADR-32).
 */
@Entity
@Table(name = "reservations", schema = "reservation")
public class Reservation {

    /** How long a reservation waits for its prepayment. */
    public static final Duration PAYMENT_WINDOW = Duration.ofMinutes(15);

    /** Up to how long before the pick-up a cancellation keeps nothing. */
    public static final Duration FREE_CANCELLATION = Duration.ofHours(48);

    /** How long after the pick-up time a reservation not picked up becomes a no-show. */
    public static final Duration NO_SHOW_AFTER = Duration.ofHours(2);

    /** How far ahead a pick-up can be booked. */
    public static final Duration BOOKING_HORIZON = Duration.ofDays(90);

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "category_code", nullable = false, updatable = false)
    private String categoryCode;

    @Column(name = "pickup_station", nullable = false, updatable = false)
    private String pickupStation;

    @Column(name = "return_station", nullable = false, updatable = false)
    private String returnStation;

    @Column(name = "pickup_at", nullable = false, updatable = false)
    private Instant pickupAt;

    @Column(name = "return_at", nullable = false, updatable = false)
    private Instant returnAt;

    @Column(name = "first_day", nullable = false, updatable = false)
    private LocalDate firstDay;

    @Column(name = "last_day", nullable = false, updatable = false)
    private LocalDate lastDay;

    @Column(name = "total_cents", nullable = false, updatable = false)
    private long totalCents;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ReservationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "payment_deadline", nullable = false, updatable = false)
    private Instant paymentDeadline;

    @Column(name = "returned_at")
    private Instant returnedAt;

    @Column(name = "occupation_released_at")
    private Instant capacityReleasedAt;

    @Column(name = "late_refund_requested_at")
    private Instant lateRefundRequestedAt;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "cancellation_fee_cents")
    private Long cancellationFeeCents;

    @Column(name = "refund_cents")
    private Long refundCents;

    @Column(name = "picked_up_at")
    private Instant pickedUpAt;

    @Column(name = "retained_cents")
    private Long retainedCents;

    protected Reservation() {
    }

    /**
     * Checks that a pick-up can be booked now.
     *
     * @param pickupAt pick-up instant
     * @param now      current instant
     * @throws BeyondBookingHorizonException if the pick-up is more than 90 days away
     */
    public static void requireWithinHorizon(Instant pickupAt, Instant now) {
        if (pickupAt.isAfter(now.plus(BOOKING_HORIZON))) {
            throw new BeyondBookingHorizonException(BOOKING_HORIZON.toDays());
        }
    }

    /**
     * Books a quote. The reservation waits 15 minutes for its prepayment.
     *
     * @param id             reservation identifier
     * @param customerId     customer who books
     * @param idempotencyKey key of the request
     * @param booked         what the quote was issued for, and its total
     * @param days           days the reservation takes up its pick-up station, in ascending order; for a one-way
     *                       reservation, at least until the end of the booking horizon
     * @param now            current instant
     * @return the reservation, in {@code PENDING_PAYMENT}
     */
    public static Reservation create(
            UUID id, UUID customerId, String idempotencyKey, BookedQuote booked, List<LocalDate> days, Instant now) {
        Objects.requireNonNull(booked, "booked");
        if (days.isEmpty()) {
            throw new IllegalArgumentException("a reservation takes up at least one day");
        }
        Reservation reservation = new Reservation();
        reservation.id = Objects.requireNonNull(id, "id");
        reservation.customerId = Objects.requireNonNull(customerId, "customerId");
        reservation.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        reservation.quoteId = booked.quoteId();
        reservation.categoryCode = booked.categoryCode();
        reservation.pickupStation = booked.pickupStation();
        reservation.returnStation = booked.returnStation();
        reservation.pickupAt = booked.period().pickupAt();
        reservation.returnAt = booked.period().returnAt();
        reservation.firstDay = days.getFirst();
        reservation.lastDay = days.getLast();
        reservation.totalCents = booked.totalCents();
        reservation.status = ReservationStatus.PENDING_PAYMENT;
        reservation.createdAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        reservation.paymentDeadline = reservation.createdAt.plus(PAYMENT_WINDOW);
        return reservation;
    }

    /**
     * Tells whether a request repeats the one that created the reservation.
     *
     * @param customer customer of the request
     * @param key      idempotency key of the request
     * @return {@code true} if the same customer sent the same key
     */
    public boolean createdBy(UUID customer, String key) {
        return customerId.equals(customer) && idempotencyKey.equals(key);
    }

    /**
     * Tells whether the reservation is still waiting for its prepayment.
     *
     * @return {@code true} in {@code PENDING_PAYMENT}
     */
    public boolean awaitsPayment() {
        return status == ReservationStatus.PENDING_PAYMENT;
    }

    /**
     * Tells whether the vehicle is returned at another station.
     *
     * @return {@code true} for a one-way reservation
     */
    public boolean oneWay() {
        return !pickupStation.equals(returnStation);
    }

    /**
     * Tells whether the reservation still takes up its pick-up station with no end.
     *
     * @return {@code true} for a one-way reservation whose occupation was not released
     */
    public boolean holdsOpenOccupation() {
        return oneWay() && holdsCapacity();
    }

    /**
     * Records that the vehicle of a one-way reservation was returned. Its occupation still counts, because the
     * capacity of the pick-up station counts the vehicle until the Fleet publishes a new one.
     *
     * @param at when the vehicle was returned
     * @return {@code true} if the return was recorded now; {@code false} if it is not one-way or was already returned
     */
    public boolean vehicleReturned(Instant at) {
        if (!oneWay() || returnedAt != null) {
            return false;
        }
        returnedAt = Objects.requireNonNull(at, "at").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * Tells whether the open occupation can stop counting: the vehicle was returned and the capacity of the pick-up
     * station was published after the return, so it no longer counts the vehicle.
     *
     * @param capacityChangedAt when the Fleet last changed the capacity of the pick-up station
     * @return {@code true} if the occupation can be released
     */
    public boolean releasableAfter(Instant capacityChangedAt) {
        return holdsOpenOccupation() && returnedAt != null && !capacityChangedAt.isBefore(returnedAt);
    }

    /**
     * Confirms a reservation whose prepayment was charged (ADR-06).
     *
     * @param paymentId payment that charged it, refunded if the reservation is cancelled
     * @return {@code true} if it was confirmed now; {@code false} if it was no longer waiting for its payment, as when
     *         the event is delivered twice
     */
    public boolean confirm(UUID paymentId) {
        if (!awaitsPayment()) {
            return false;
        }
        status = ReservationStatus.CONFIRMED;
        this.paymentId = Objects.requireNonNull(paymentId, "paymentId");
        return true;
    }

    /**
     * Cancels a confirmed reservation before its pick-up. Up to 48 hours before the pick-up nothing is kept; after
     * that, the price of one day, at most the total. The rest is refunded and the capacity must then be released.
     *
     * @param now         current instant
     * @param oneDayCents price of one day of the quote it booked, in cents
     * @param reason      why it is cancelled, or {@code null}
     * @throws ReservationNotCancellableException if it is not confirmed, or its pick-up time has come
     */
    public void cancel(Instant now, long oneDayCents, String reason) {
        if (status != ReservationStatus.CONFIRMED || !now.isBefore(pickupAt)) {
            throw new ReservationNotCancellableException(id, status);
        }
        long fee = now.isAfter(pickupAt.minus(FREE_CANCELLATION)) ? Math.min(oneDayCents, totalCents) : 0;
        status = ReservationStatus.CANCELLED;
        cancelledAt = now.truncatedTo(ChronoUnit.MICROS);
        cancellationReason = reason == null || reason.isBlank() ? null : reason.strip();
        cancellationFeeCents = fee;
        refundCents = totalCents - fee;
    }

    /**
     * Records that the prepayment could not be charged; the capacity must then be released.
     *
     * @return {@code true} if the payment failed now; {@code false} if it was no longer waiting for its payment, as
     *         when the event is delivered twice
     */
    public boolean paymentFailed() {
        if (!awaitsPayment()) {
            return false;
        }
        status = ReservationStatus.PAYMENT_FAILED;
        return true;
    }

    /**
     * Expires a reservation whose prepayment did not complete within its 15 minutes; the capacity must then be
     * released.
     *
     * @param now current instant
     * @return {@code true} if it expired now; {@code false} if it is no longer waiting for its payment, or its
     *         deadline has not passed yet
     */
    public boolean expire(Instant now) {
        if (!awaitsPayment() || now.isBefore(paymentDeadline)) {
            return false;
        }
        status = ReservationStatus.EXPIRED;
        return true;
    }

    /**
     * Records that a payment completed after the reservation expired must be refunded in full, once.
     *
     * @param now current instant
     * @return {@code true} if the refund is requested now; {@code false} if the reservation did not expire or its
     *         refund was already requested, as when the payment is delivered twice
     */
    public boolean requestLateRefund(Instant now) {
        if (status != ReservationStatus.EXPIRED || lateRefundRequestedAt != null) {
            return false;
        }
        lateRefundRequestedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * Records that the customer picked up the vehicle: the reservation is fulfilled by its rental agreement.
     *
     * @param at when the vehicle was picked up
     * @return {@code true} if it was fulfilled now; {@code false} if it was not confirmed, as when the event is
     *         delivered twice
     */
    public boolean fulfil(Instant at) {
        if (status != ReservationStatus.CONFIRMED) {
            return false;
        }
        status = ReservationStatus.FULFILLED;
        pickedUpAt = Objects.requireNonNull(at, "at").truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    /**
     * Tells whether the customer did not show up: the reservation is still confirmed 2 hours after its pick-up time.
     *
     * @param now current instant
     * @return {@code true} if it must become a no-show
     */
    public boolean noShowAt(Instant now) {
        return status == ReservationStatus.CONFIRMED && !now.isBefore(pickupAt.plus(NO_SHOW_AFTER));
    }

    /**
     * Marks a reservation whose customer did not show up. The price of one day is kept, at most the total, and the
     * rest is refunded; the capacity must then be released.
     *
     * @param now         current instant
     * @param oneDayCents price of one day of the quote it booked, in cents
     * @throws IllegalStateException if it is not a no-show at {@code now}
     */
    public void markNoShow(Instant now, long oneDayCents) {
        if (!noShowAt(now)) {
            throw new IllegalStateException("The reservation " + id + " is not a no-show in " + status);
        }
        status = ReservationStatus.NO_SHOW;
        retainedCents = Math.min(oneDayCents, totalCents);
        refundCents = totalCents - retainedCents;
    }

    /**
     * Tells whether the reservation still takes up capacity at its pick-up station.
     *
     * @return {@code true} until its capacity or its open occupation is released
     */
    public boolean holdsCapacity() {
        return capacityReleasedAt == null;
    }

    /**
     * Records that the reservation no longer takes up its pick-up station: its days, or its open occupation, were
     * freed.
     *
     * @param now current instant
     */
    public void releaseCapacity(Instant now) {
        if (!holdsCapacity()) {
            throw new IllegalStateException("The reservation " + id + " already released its capacity");
        }
        capacityReleasedAt = Objects.requireNonNull(now, "now").truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public UUID customerId() {
        return customerId;
    }

    public UUID quoteId() {
        return quoteId;
    }

    public String categoryCode() {
        return categoryCode;
    }

    public String pickupStation() {
        return pickupStation;
    }

    public String returnStation() {
        return returnStation;
    }

    public Instant pickupAt() {
        return pickupAt;
    }

    public Instant returnAt() {
        return returnAt;
    }

    public LocalDate firstDay() {
        return firstDay;
    }

    public LocalDate lastDay() {
        return lastDay;
    }

    public long totalCents() {
        return totalCents;
    }

    public ReservationStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant paymentDeadline() {
        return paymentDeadline;
    }

    public Instant returnedAt() {
        return returnedAt;
    }

    public Instant capacityReleasedAt() {
        return capacityReleasedAt;
    }

    public Instant lateRefundRequestedAt() {
        return lateRefundRequestedAt;
    }

    public UUID paymentId() {
        return paymentId;
    }

    public Instant cancelledAt() {
        return cancelledAt;
    }

    public String cancellationReason() {
        return cancellationReason;
    }

    public Long cancellationFeeCents() {
        return cancellationFeeCents;
    }

    public Long refundCents() {
        return refundCents;
    }

    public Instant pickedUpAt() {
        return pickedUpAt;
    }

    public Long retainedCents() {
        return retainedCents;
    }
}
