package pt.rentporto.booking.pricing.domain.model;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import pt.rentporto.booking.pricing.domain.exception.QuoteExpiredException;

/**
 * Detailed price of a rental, valid for 15 minutes. It is immutable: it keeps its lines and terms when the price list
 * changes, so the reservation and the receipt never price again (ADR-14, ADR-32).
 */
@Entity
@Table(schema = "pricing", name = "quotes")
public class Quote {

    /** How long a quote can be booked. */
    public static final Duration VALIDITY = Duration.ofMinutes(15);

    @Id
    private UUID id;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "category_code", nullable = false, updatable = false)
    private String categoryCode;

    @Column(name = "pickup_station", nullable = false, updatable = false)
    private String pickupStation;

    @Column(name = "return_station", nullable = false, updatable = false)
    private String returnStation;

    @Embedded
    private RentalPeriod period;

    @Column(name = "rental_days", nullable = false, updatable = false)
    private int rentalDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "driver_age_band", nullable = false, updatable = false)
    private DriverAgeBand driverAgeBand;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(schema = "pricing", name = "quote_lines", joinColumns = @JoinColumn(name = "quote_id"))
    @OrderColumn(name = "line_order")
    private List<PriceLine> lines = new ArrayList<>();

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "vat_cents", nullable = false))
    private Money vat;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "total_cents", nullable = false))
    private Money total;

    @Embedded
    @AttributeOverride(name = "cents", column = @Column(name = "daily_rate_cents", nullable = false))
    private Money dailyRate;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(schema = "pricing", name = "quote_extras", joinColumns = @JoinColumn(name = "quote_id"))
    @OrderColumn(name = "extra_order")
    private List<ContractExtra> extras = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "coverage", nullable = false, updatable = false)
    private CoverageCode coverage;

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

    protected Quote() {
    }

    /**
     * Issues a quote.
     *
     * @param id             identifier
     * @param request        what was asked
     * @param price          price of the request
     * @param issuedAt       now; the quote expires 15 minutes later
     * @param idempotencyKey key of the request, or {@code null}
     * @return the quote
     */
    public static Quote issue(UUID id, RentalRequest request, Price price, Instant issuedAt, String idempotencyKey) {
        Quote quote = new Quote();
        quote.id = Objects.requireNonNull(id, "id");
        quote.idempotencyKey = idempotencyKey;
        quote.issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
        quote.expiresAt = issuedAt.plus(VALIDITY);
        quote.categoryCode = request.categoryCode();
        quote.pickupStation = request.pickupStation();
        quote.returnStation = request.returnStation();
        quote.period = request.period();
        quote.rentalDays = price.rentalDays();
        quote.driverAgeBand = price.driverAgeBand();
        quote.lines.addAll(price.lines());
        quote.vat = price.vat();
        quote.total = price.total();
        ContractTerms terms = price.terms();
        quote.dailyRate = terms.dailyRate();
        quote.extras.addAll(terms.extras());
        quote.coverage = terms.coverage();
        quote.excess = terms.excess();
        quote.deposit = terms.deposit();
        quote.fuelPricePerLitre = terms.fuelPricePerLitre();
        quote.refuellingFee = terms.refuellingFee();
        return quote;
    }

    /**
     * Fails if the quote can no longer be booked.
     *
     * @param now current instant
     * @throws QuoteExpiredException if 15 minutes have passed since it was issued
     */
    public void checkValidAt(Instant now) {
        if (!now.isBefore(expiresAt)) {
            throw new QuoteExpiredException(id);
        }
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

    public RentalPeriod period() {
        return period;
    }

    public int rentalDays() {
        return rentalDays;
    }

    public DriverAgeBand driverAgeBand() {
        return driverAgeBand;
    }

    public List<PriceLine> lines() {
        return List.copyOf(lines);
    }

    public Money vat() {
        return vat;
    }

    public Money total() {
        return total;
    }

    public ContractTerms terms() {
        return new ContractTerms(dailyRate, extras, coverage, excess, deposit, fuelPricePerLitre, refuellingFee);
    }
}
