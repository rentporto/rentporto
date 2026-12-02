package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Commitment to deliver a vehicle of a category, at a station, in a period. Its state is the state of the booking
 * saga (ADR-06), and it freezes the terms of the quote it booked (ADR-09). While it holds capacity, it occupies its
 * pick-up station from its first to its last day occupied; a one-way rental, until the Fleet counts its return
 * (ADR-33).
 */
@Entity
@Table(schema = "reservation", name = "reservations")
public class Reservation {

    /** How long a reservation waits for its prepayment. */
    public static final Duration PAYMENT_WINDOW = Duration.ofMinutes(15);

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "category_code", nullable = false, updatable = false)
    private String categoryCode;

    @Column(name = "pickup_station", nullable = false, updatable = false)
    private String pickupStation;

    @Column(name = "return_station", nullable = false, updatable = false)
    private String returnStation;

    @Embedded
    private RentalPeriod period;

    @Enumerated(EnumType.STRING)
    @Column(name = "driver_age_band", nullable = false, updatable = false)
    private DriverAgeBand driverAgeBand;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "total_cents", nullable = false))
    private Money total;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "daily_rate_cents", nullable = false))
    private Money dailyRate;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(schema = "reservation", name = "reservation_extras",
            joinColumns = @JoinColumn(name = "reservation_id"))
    @OrderColumn(name = "extra_order")
    private List<ContractExtra> extras = new ArrayList<>();

    @Column(name = "coverage", nullable = false, updatable = false)
    private String coverage;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "excess_cents", nullable = false))
    private Money excess;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "deposit_cents", nullable = false))
    private Money deposit;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "fuel_price_per_litre_cents", nullable = false))
    private Money fuelPricePerLitre;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "refuelling_fee_cents", nullable = false))
    private Money refuellingFee;

    @Column(name = "first_day_occupied", nullable = false, updatable = false)
    private LocalDate firstDayOccupied;

    @Column(name = "last_day_occupied", nullable = false, updatable = false)
    private LocalDate lastDayOccupied;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "payment_deadline", nullable = false, updatable = false)
    private Instant paymentDeadline;

    @Column(name = "vehicle_returned_at")
    private Instant vehicleReturnedAt;

    @Column(name = "open_occupation_closed", nullable = false)
    private boolean openOccupationClosed;

    protected Reservation() {
    }

    /**
     * Books a quote. The reservation waits 15 minutes for its prepayment.
     *
     * @param id             identifier
     * @param customerId     customer who books
     * @param quote          quote booked
     * @param daysOccupied   days it occupies its pick-up station, in ascending order
     * @param now            current instant
     * @param idempotencyKey key of the request
     * @return the reservation, in {@code PENDING_PAYMENT}
     */
    public static Reservation create(UUID id, UUID customerId, Quote quote, List<LocalDate> daysOccupied,
            Instant now, String idempotencyKey) {
        Reservation reservation = new Reservation();
        reservation.id = Objects.requireNonNull(id, "id");
        reservation.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        reservation.customerId = Objects.requireNonNull(customerId, "customerId");
        reservation.quoteId = quote.quoteId();
        reservation.categoryCode = quote.categoryCode();
        reservation.pickupStation = quote.pickupStation();
        reservation.returnStation = quote.returnStation();
        reservation.period = quote.period();
        reservation.driverAgeBand = quote.driverAgeBand();
        reservation.total = quote.total();
        ContractTerms terms = quote.terms();
        reservation.dailyRate = terms.dailyRate();
        reservation.extras.addAll(terms.extras());
        reservation.coverage = terms.coverage();
        reservation.excess = terms.excess();
        reservation.deposit = terms.deposit();
        reservation.fuelPricePerLitre = terms.fuelPricePerLitre();
        reservation.refuellingFee = terms.refuellingFee();
        reservation.firstDayOccupied = daysOccupied.getFirst();
        reservation.lastDayOccupied = daysOccupied.getLast();
        reservation.status = ReservationStatus.PENDING_PAYMENT;
        reservation.createdAt = Objects.requireNonNull(now, "now");
        reservation.paymentDeadline = now.plus(PAYMENT_WINDOW);
        return reservation;
    }

    /**
     * Records that the vehicle was returned. A one-way rental keeps occupying its pick-up station until the Fleet
     * publishes the capacity of that station after the return.
     *
     * @param returnedAt when the vehicle was returned
     */
    public void vehicleReturned(Instant returnedAt) {
        if (vehicleReturnedAt == null) {
            vehicleReturnedAt = Objects.requireNonNull(returnedAt, "returnedAt");
        }
    }

    /**
     * Stops counting the open occupation of a one-way rental, once its vehicle was returned and the Fleet has
     * published a capacity of the pick-up station after the return (ADR-33).
     *
     * @param capacityChangedAt when the Fleet published the capacity of the pick-up station last
     * @return {@code true} if the open occupation stops counting now, so its days must be released
     */
    public boolean closeOpenOccupation(Instant capacityChangedAt) {
        if (!oneWay() || openOccupationClosed || vehicleReturnedAt == null
                || !capacityChangedAt.isAfter(vehicleReturnedAt)) {
            return false;
        }
        openOccupationClosed = true;
        return true;
    }

    /**
     * Tells whether the vehicle is returned at another station.
     *
     * @return {@code true} for a one-way rental
     */
    public boolean oneWay() {
        return !pickupStation.equals(returnStation);
    }

    public UUID id() {
        return id;
    }

    public String idempotencyKey() {
        return idempotencyKey;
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

    public RentalPeriod period() {
        return period;
    }

    public DriverAgeBand driverAgeBand() {
        return driverAgeBand;
    }

    public Money total() {
        return total;
    }

    public ContractTerms terms() {
        return new ContractTerms(dailyRate, extras, coverage, excess, deposit, fuelPricePerLitre, refuellingFee);
    }

    public LocalDate firstDayOccupied() {
        return firstDayOccupied;
    }

    public LocalDate lastDayOccupied() {
        return lastDayOccupied;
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

    public Instant vehicleReturnedAt() {
        return vehicleReturnedAt;
    }

    public boolean openOccupationClosed() {
        return openOccupationClosed;
    }
}
