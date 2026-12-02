package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;

/**
 * Categories published by the Fleet. Implemented in the infrastructure.
 */
public interface PublishedCategories {

    /**
     * Finds a category.
     *
     * @param code ACRISS code
     * @return the category, if the Fleet published it
     */
    Optional<PublishedCategory> withCode(String code);

    /**
     * Finds a category and locks it until the end of the transaction, so that its rate card is changed by one
     * request at a time.
     *
     * @param code ACRISS code
     * @return the category, if the Fleet published it
     */
    Optional<PublishedCategory> lockWithCode(String code);

    /**
     * Stores a category published for the first time.
     *
     * @param category the category
     */
    void add(PublishedCategory category);
}
