package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import pt.rentporto.booking.pricing.domain.exception.InvalidSeasonException;
import pt.rentporto.booking.pricing.domain.exception.OverlappingSeasonsException;

/**
 * Date range whose daily rates are multiplied, e.g. the high season. Each day belongs to one season at most, so the
 * multiplier of a day is never ambiguous. Its effect on the price is applied by the quotes (RP-24).
 */
@Entity
@Table(name = "seasons", schema = "pricing")
public class Season {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "first_day", nullable = false)
    private LocalDate firstDay;

    @Column(name = "last_day", nullable = false)
    private LocalDate lastDay;

    @Column(name = "multiplier", nullable = false)
    private BigDecimal multiplier;

    protected Season() {
    }

    /**
     * Creates a season.
     *
     * @param name       name, e.g. {@code High}
     * @param firstDay   first day of the season
     * @param lastDay    last day of the season; not before the first
     * @param multiplier factor applied to the daily rate; more than zero
     * @return the season
     * @throws InvalidSeasonException if the last day is before the first or the multiplier is not positive
     */
    public static Season of(String name, LocalDate firstDay, LocalDate lastDay, BigDecimal multiplier) {
        Season season = new Season();
        season.name = Objects.requireNonNull(name, "name").strip();
        season.firstDay = Objects.requireNonNull(firstDay, "firstDay");
        season.lastDay = Objects.requireNonNull(lastDay, "lastDay");
        season.multiplier = Objects.requireNonNull(multiplier, "multiplier");
        if (lastDay.isBefore(firstDay)) {
            throw new InvalidSeasonException(season.name + " ends before it starts");
        }
        if (multiplier.signum() <= 0) {
            throw new InvalidSeasonException("The multiplier of " + season.name + " must be more than zero");
        }
        return season;
    }

    /**
     * Checks that no day belongs to two seasons of a list.
     *
     * @param seasons the seasons
     * @throws OverlappingSeasonsException if two seasons share a day
     */
    public static void requireNoOverlap(List<Season> seasons) {
        List<Season> byFirstDay = seasons.stream().sorted(Comparator.comparing(Season::firstDay)).toList();
        for (int i = 1; i < byFirstDay.size(); i++) {
            Season previous = byFirstDay.get(i - 1);
            Season next = byFirstDay.get(i);
            if (!next.firstDay.isAfter(previous.lastDay)) {
                throw new OverlappingSeasonsException(previous.name, next.name);
            }
        }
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
