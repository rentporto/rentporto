package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Detailed price of a rental, immutable and valid for 15 minutes. Every line is stored, so the reservation and the
 * receipt never recalculate (ADR-14).
 *
 * <p>The base rate is the daily rate of the category, read when the quote is issued, times the days of the rental.
 * Seasons, the duration discount, extras, the coverage price and the fees come in RP-24.
 */
@Entity
@Table(name = "quotes", schema = "pricing")
public class Quote {

    /** How long a quote can be booked after it is issued. */
    public static final Duration VALIDITY = Duration.ofMinutes(15);

    /** VAT on the sum of the lines (ADR-14). */
    static final BigDecimal VAT_RATE = new BigDecimal("0.23");

    private static final long MINUTES_PER_DAY = Duration.ofDays(1).toMinutes();
    private static final long TOLERANCE_MINUTES = 59;

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "category_code", nullable = false)
    private String categoryCode;

    @Column(name = "pickup_station", nullable = false)
    private String pickupStation;

    @Column(name = "return_station", nullable = false)
    private String returnStation;

    @Column(name = "pickup_at", nullable = false)
    private Instant pickupAt;

    @Column(name = "return_at", nullable = false)
    private Instant returnAt;

    @Column(name = "rental_days", nullable = false)
    private int rentalDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "driver_age_band", nullable = false)
    private DriverAgeBand driverAgeBand;

    @Enumerated(EnumType.STRING)
    @Column(name = "coverage", nullable = false)
    private CoverageCode coverage;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "quote_lines", schema = "pricing", joinColumns = @JoinColumn(name = "quote_id"))
    @OrderColumn(name = "position")
    private List<QuoteLine> lines = new ArrayList<>();

    @Column(name = "vat_cents", nullable = false)
    private long vatCents;

    @Column(name = "total_cents", nullable = false)
    private long totalCents;

    @Column(name = "excess_cents", nullable = false)
    private long excessCents;

    @Column(name = "deposit_cents", nullable = false)
    private long depositCents;

    protected Quote() {
    }

    /**
     * Issues a quote.
     *
     * @param id             quote identifier
     * @param idempotencyKey key of the request, or {@code null}
     * @param rental         what the customer wants to rent
     * @param rateCard       rate card of the category, as it is now
     * @param coverage       coverage chosen, as it is now
     * @param now            current instant
     * @return the quote
     */
    public static Quote issue(
            UUID id, String idempotencyKey, RentalRequest rental, RateCard rateCard, Coverage coverage, Instant now) {
        Objects.requireNonNull(rental, "rental");
        if (!rental.categoryCode().equals(rateCard.categoryCode())) {
            throw new IllegalArgumentException("the rate card is of another category");
        }
        if (rental.coverage() != coverage.code()) {
            throw new IllegalArgumentException("the coverage is not the one chosen");
        }
        Quote quote = new Quote();
        quote.id = Objects.requireNonNull(id, "id");
        quote.idempotencyKey = idempotencyKey;
        quote.issuedAt = Objects.requireNonNull(now, "now");
        quote.expiresAt = now.plus(VALIDITY);
        quote.categoryCode = rental.categoryCode();
        quote.pickupStation = rental.pickupStation();
        quote.returnStation = rental.returnStation();
        quote.pickupAt = rental.pickupAt();
        quote.returnAt = rental.returnAt();
        quote.rentalDays = rentalDays(Duration.between(rental.pickupAt(), rental.returnAt()));
        quote.driverAgeBand = rental.driverAgeBand();
        quote.coverage = coverage.code();
        quote.lines.add(baseRate(rateCard.dailyRate(), quote.rentalDays));
        Money subtotal = quote.lines.stream().map(QuoteLine::amount).reduce(Money.ZERO, Money::plus);
        Money vat = subtotal.times(VAT_RATE);
        quote.vatCents = vat.cents();
        quote.totalCents = subtotal.plus(vat).cents();
        quote.excessCents = coverage.excess().cents();
        quote.depositCents = coverage.deposit().cents();
        return quote;
    }

    /**
     * Days a rental is charged as: each started 24-hour day, with a tolerance of 59 minutes, and at least one, like
     * the rental agreement counts them at the return.
     *
     * @param duration time between the pick-up and the return
     * @return the days charged
     */
    static int rentalDays(Duration duration) {
        long minutes = duration.toMinutes();
        long days = minutes <= TOLERANCE_MINUTES ? 0 : Math.ceilDiv(minutes - TOLERANCE_MINUTES, MINUTES_PER_DAY);
        return Math.toIntExact(Math.max(1, days));
    }

    private static QuoteLine baseRate(Money dailyRate, int days) {
        String description = String.format(Locale.ROOT, "%d %s at %d.%02d EUR per day",
                days, days == 1 ? "day" : "days", dailyRate.cents() / 100, dailyRate.cents() % 100);
        return QuoteLine.of(QuoteLineType.BASE_RATE, description, dailyRate.times(BigDecimal.valueOf(days)));
    }

    /**
     * Tells whether a request repeats the one that issued the quote.
     *
     * @param key idempotency key of the request, or {@code null}
     * @return {@code true} if the quote was issued with this key
     */
    public boolean issuedWith(String key) {
        return key != null && key.equals(idempotencyKey);
    }

    public UUID id() {
        return id;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public Instant issuedAt() {
        return issuedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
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

    public int rentalDays() {
        return rentalDays;
    }

    public DriverAgeBand driverAgeBand() {
        return driverAgeBand;
    }

    public CoverageCode coverage() {
        return coverage;
    }

    public List<QuoteLine> lines() {
        return List.copyOf(lines);
    }

    public Money vat() {
        return Money.ofCents(vatCents);
    }

    public Money total() {
        return Money.ofCents(totalCents);
    }

    public Money excess() {
        return Money.ofCents(excessCents);
    }

    public Money securityDeposit() {
        return Money.ofCents(depositCents);
    }
}
