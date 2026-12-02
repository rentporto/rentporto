package pt.rentporto.booking.pricing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/**
 * Vehicle category published by the Fleet. Pricing only rates the categories the Fleet has published, by their
 * ACRISS code.
 */
@Entity
@Table(schema = "pricing", name = "categories")
public class PublishedCategory {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    protected PublishedCategory() {
    }

    public PublishedCategory(String code, String name) {
        this.code = Objects.requireNonNull(code, "code");
        this.name = Objects.requireNonNull(name, "name");
    }

    /**
     * Takes the name the Fleet published last.
     *
     * @param name new name
     */
    public void rename(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }
}
