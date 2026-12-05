package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * How many vehicles of a category a station can deliver, as the Fleet publishes it. A read model: only the Fleet
 * changes it, through its events.
 */
@Entity
@Table(name = "capacity_views", schema = "reservation")
public class CapacityView {

    @EmbeddedId
    private StationCategory id;

    @Column(name = "capacity", nullable = false)
    private int capacity;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected CapacityView() {
    }

    /**
     * Records the capacity of a category at a station the first time the Fleet publishes it.
     *
     * @param id        station and category
     * @param capacity  vehicles the station can deliver; not negative
     * @param changedAt when the Fleet changed it
     * @return the view
     */
    public static CapacityView of(StationCategory id, int capacity, Instant changedAt) {
        CapacityView view = new CapacityView();
        view.id = Objects.requireNonNull(id, "id");
        view.set(capacity, changedAt);
        return view;
    }

    /**
     * Applies a later capacity, which replaces the previous one. A change older than the last one applied arrived out
     * of order and is ignored.
     *
     * @param capacity  vehicles the station can deliver; not negative
     * @param changedAt when the Fleet changed it
     * @return {@code true} if the change was applied
     */
    public boolean change(int capacity, Instant changedAt) {
        if (Objects.requireNonNull(changedAt, "changedAt").isBefore(this.changedAt)) {
            return false;
        }
        set(capacity, changedAt);
        return true;
    }

    private void set(int capacity, Instant changedAt) {
        if (capacity < 0) {
            throw new IllegalArgumentException("capacity must be >= 0, was " + capacity);
        }
        this.capacity = capacity;
        this.changedAt = Objects.requireNonNull(changedAt, "changedAt");
    }

    public StationCategory id() {
        return id;
    }

    public int capacity() {
        return capacity;
    }

    public Instant changedAt() {
        return changedAt;
    }
}
