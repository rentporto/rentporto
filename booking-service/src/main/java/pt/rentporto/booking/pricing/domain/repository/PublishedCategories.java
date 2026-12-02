package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;

/**
 * Categories published by the Fleet.
 */
public interface PublishedCategories {

    Optional<PublishedCategory> withCode(String code);

    void add(PublishedCategory category);
}
