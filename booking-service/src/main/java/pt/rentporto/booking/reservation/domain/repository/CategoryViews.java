package pt.rentporto.booking.reservation.domain.repository;

import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.reservation.domain.model.CategoryView;

/**
 * Categories published by the Fleet.
 */
public interface CategoryViews {

    Optional<CategoryView> withCode(String categoryCode);

    /**
     * Every category, by code.
     *
     * @return the categories
     */
    List<CategoryView> all();

    void add(CategoryView category);
}
