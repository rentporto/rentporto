package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Capacity of a category at a station on a day: how many vehicles the Fleet says the station can deliver, and how
 * many reservations already occupy it. The availability is the difference. The row is also what a reservation locks,
 * so the last vehicle is never promised twice (ADR-33).
 */
@Entity
@Table(schema = "reservation", name = "capacity_views")
public class CapacityView {

    @EmbeddedId
    private CapacityViewId id;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int reserved;

    @Column(name = "capacity_changed_at", nullable = false)
    private Instant capacityChangedAt;

    protected CapacityView() {
    }

    /**
     * Creates the day with the capacity the Fleet published and no reservations.
     *
     * @param id                category, station and day
     * @param capacity          capacity published
     * @param capacityChangedAt when the Fleet published it
     */
    public CapacityView(CapacityViewId id, int capacity, Instant capacityChangedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.capacity = capacity;
        this.capacityChangedAt = Objects.requireNonNull(capacityChangedAt, "capacityChangedAt");
    }

    /**
     * Takes a capacity published by the Fleet, unless a later one was already taken.
     *
     * @param capacity  new capacity
     * @param changedAt when the Fleet published it
     * @return {@code true} if the capacity was taken
     */
    public boolean changeCapacity(int capacity, Instant changedAt) {
        if (changedAt.isBefore(capacityChangedAt)) {
            return false;
        }
        this.capacity = capacity;
        this.capacityChangedAt = changedAt;
        return true;
    }

    /**
     * Counts a reservation that occupies the station on the day.
     *
     * @throws IllegalStateException if no vehicle is available on the day
     */
    public void occupy() {
        if (availability() < 1) {
            throw new IllegalStateException("No vehicle of " + id.categoryCode() + " left at " + id.stationCode()
                    + " on " + id.day());
        }
        reserved++;
    }

    /**
     * Stops counting a reservation that occupied the station on the day.
     */
    public void release() {
        reserved = Math.max(0, reserved - 1);
    }

    /**
     * Vehicles that can still be promised on the day.
     *
     * @return the capacity minus the reservations, never negative
     */
    public int availability() {
        return Math.max(0, capacity - reserved);
    }

    public CapacityViewId id() {
        return id;
    }

    public int capacity() {
        return capacity;
    }

    public int reserved() {
        return reserved;
    }

    public Instant capacityChangedAt() {
        return capacityChangedAt;
    }
}
