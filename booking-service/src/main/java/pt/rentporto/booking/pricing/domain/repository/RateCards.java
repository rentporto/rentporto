package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.RateCard;

/**
 * Rate cards of the categories. Implemented in the infrastructure.
 */
public interface RateCards {

    /**
     * Finds the rate card of a category.
     *
     * @param categoryCode ACRISS code
     * @return the rate card, if the category has one
     */
    Optional<RateCard> of(String categoryCode);

    /**
     * Stores a new rate card or the change to one.
     *
     * @param rateCard the rate card
     */
    void save(RateCard rateCard);
}
