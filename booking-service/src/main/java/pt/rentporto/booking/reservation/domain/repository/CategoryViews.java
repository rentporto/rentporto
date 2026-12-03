package pt.rentporto.booking.reservation.domain.repository;

import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.reservation.domain.model.CategoryView;

/**
 * Categories published by the Fleet. Implemented in the infrastructure.
 */
public interface CategoryViews {

    /**
     * Lists the categories.
     *
     * @return every category, by code
     */
    List<CategoryView> all();

    /**
     * Finds a category.
     *
     * @param code ACRISS code
     * @return the category, if the Fleet published it
     */
    Optional<CategoryView> withCode(String code);

    /**
     * Stores a category published for the first time.
     *
     * @param category the category
     */
    void add(CategoryView category);
}
