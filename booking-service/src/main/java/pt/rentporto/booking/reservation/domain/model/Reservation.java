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

/**
 * Commitment to deliver a vehicle of a category at a station for a period (ADR-10). Its state is the state of the
 * booking saga (ADR-06); while it holds capacity, it takes up its pick-up station on every day of the period. The
 * contract terms are those of the immutable quote it booked (ADR-09, ADR-32).
 */
@Entity
@Table(name = "reservations", schema = "reservation")
public class Reservation {

    /** How long a reservation waits for its prepayment. */
    public static final Duration PAYMENT_WINDOW = Duration.ofMinutes(15);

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
     * @param days           days the reservation takes up its pick-up station, in ascending order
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
}
