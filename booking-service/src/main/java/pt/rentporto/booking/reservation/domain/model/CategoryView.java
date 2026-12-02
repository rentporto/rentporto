package pt.rentporto.booking.reservation.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Vehicle category as the Fleet publishes it in {@code VehicleCategoryChanged}: its name and the minimum age and years
 * of licence of the driver. Reservations know categories, never vehicles (ADR-10).
 */
@Entity
@Table(schema = "reservation", name = "category_views")
public class CategoryView {

    @Id
    @Column(name = "category_code")
    private String categoryCode;

    @Column(nullable = false)
    private String name;

    @Column(name = "minimum_age", nullable = false)
    private int minimumAge;

    @Column(name = "minimum_license_years", nullable = false)
    private int minimumLicenseYears;

    protected CategoryView() {
    }

    public CategoryView(String categoryCode, String name, int minimumAge, int minimumLicenseYears) {
        this.categoryCode = Objects.requireNonNull(categoryCode, "categoryCode");
        change(name, minimumAge, minimumLicenseYears);
    }

    /**
     * Takes the definition the Fleet published last.
     *
     * @param name                name of the category
     * @param minimumAge          minimum age of the driver
     * @param minimumLicenseYears minimum years of licence of the driver
     */
    public void change(String name, int minimumAge, int minimumLicenseYears) {
        this.name = Objects.requireNonNull(name, "name");
        this.minimumAge = minimumAge;
        this.minimumLicenseYears = minimumLicenseYears;
    }

    public String categoryCode() {
        return categoryCode;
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
