package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Vehicle category as the Fleet publishes it, with the requirements a driver must meet. A read model: only the Fleet
 * changes it, through its events.
 */
@Entity
@Table(name = "category_views", schema = "reservation")
public class CategoryView {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "minimum_age", nullable = false)
    private int minimumAge;

    @Column(name = "minimum_license_years", nullable = false)
    private int minimumLicenseYears;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected CategoryView() {
    }

    /**
     * Records a category the first time the Fleet publishes it.
     *
     * @param code                ACRISS code
     * @param name                name of the category
     * @param minimumAge          minimum driver age
     * @param minimumLicenseYears minimum years since the driving licence was issued
     * @param changedAt           when the Fleet changed it
     * @return the view
     */
    public static CategoryView of(
            String code, String name, int minimumAge, int minimumLicenseYears, Instant changedAt) {
        CategoryView view = new CategoryView();
        view.code = Objects.requireNonNull(code, "code");
        view.set(name, minimumAge, minimumLicenseYears, changedAt);
        return view;
    }

    /**
     * Applies a later change of the Fleet. A change older than the last one applied arrived out of order and is
     * ignored.
     *
     * @param name                name of the category
     * @param minimumAge          minimum driver age
     * @param minimumLicenseYears minimum years since the driving licence was issued
     * @param changedAt           when the Fleet changed it
     * @return {@code true} if the change was applied
     */
    public boolean change(String name, int minimumAge, int minimumLicenseYears, Instant changedAt) {
        if (Objects.requireNonNull(changedAt, "changedAt").isBefore(this.changedAt)) {
            return false;
        }
        set(name, minimumAge, minimumLicenseYears, changedAt);
        return true;
    }

    private void set(String name, int minimumAge, int minimumLicenseYears, Instant changedAt) {
        if (minimumAge < 0 || minimumLicenseYears < 0) {
            throw new IllegalArgumentException("the driver requirements must not be negative");
        }
        this.name = Objects.requireNonNull(name, "name");
        this.minimumAge = minimumAge;
        this.minimumLicenseYears = minimumLicenseYears;
        this.changedAt = Objects.requireNonNull(changedAt, "changedAt");
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public int minimumAge() {
        return minimumAge;
    }

    public int minimumLicenseYears() {
        return minimumLicenseYears;
    }
}
