package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Vehicle category published by the Fleet in {@code VehicleCategoryChanged}. Pricing keeps only what it needs to
 * know that a rate can be set for it; the Fleet stays the owner of the category.
 */
@Entity
@Table(name = "categories", schema = "pricing")
public class PublishedCategory {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected PublishedCategory() {
    }

    /**
     * Records a category the first time the Fleet publishes it.
     *
     * @param code      ACRISS code
     * @param name      name of the category
     * @param changedAt when the Fleet changed it
     * @return the category
     */
    public static PublishedCategory publish(String code, String name, Instant changedAt) {
        PublishedCategory category = new PublishedCategory();
        category.code = Objects.requireNonNull(code, "code");
        category.name = Objects.requireNonNull(name, "name");
        category.changedAt = Objects.requireNonNull(changedAt, "changedAt");
        return category;
    }

    /**
     * Applies a later change of the Fleet. A change older than the last one applied arrived out of order and is
     * ignored.
     *
     * @param name      name of the category
     * @param changedAt when the Fleet changed it
     * @return {@code true} if the change was applied
     */
    public boolean change(String name, Instant changedAt) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(changedAt, "changedAt");
        if (changedAt.isBefore(this.changedAt)) {
            return false;
        }
        this.name = name;
        this.changedAt = changedAt;
        return true;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }
}
