package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import pt.rentporto.booking.pricing.domain.exception.InvalidPriceListException;

/**
 * Range of dates whose daily rates are multiplied, e.g. the high season. Each day of a rental uses the multiplier of
 * the season of its date.
 */
@Entity
@Table(schema = "pricing", name = "seasons")
public class Season {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "first_day", nullable = false)
    private LocalDate firstDay;

    @Column(name = "last_day", nullable = false)
    private LocalDate lastDay;

    @Column(nullable = false)
    private BigDecimal multiplier;

    protected Season() {
    }

    /**
     * Creates a season.
     *
     * @param name       e.g. {@code High}
     * @param firstDay   first day, included
     * @param lastDay    last day, included; not before the first
     * @param multiplier factor of the daily rate; positive
     * @throws InvalidPriceListException if the days or the multiplier are not valid
     */
    public Season(String name, LocalDate firstDay, LocalDate lastDay, BigDecimal multiplier) {
        this.name = Objects.requireNonNull(name, "name");
        this.firstDay = Objects.requireNonNull(firstDay, "firstDay");
        this.lastDay = Objects.requireNonNull(lastDay, "lastDay");
        this.multiplier = Objects.requireNonNull(multiplier, "multiplier");
        if (lastDay.isBefore(firstDay)) {
            throw new InvalidPriceListException("The season " + name + " ends before it starts");
        }
        if (multiplier.signum() <= 0) {
            throw new InvalidPriceListException("The multiplier of the season " + name + " must be positive");
        }
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(firstDay) && !date.isAfter(lastDay);
    }

    public boolean overlaps(Season other) {
        return !other.lastDay.isBefore(firstDay) && !other.firstDay.isAfter(lastDay);
    }

    public String name() {
        return name;
    }

    public LocalDate firstDay() {
        return firstDay;
    }

    public LocalDate lastDay() {
        return lastDay;
    }

    public BigDecimal multiplier() {
        return multiplier;
    }
}
