package pt.rentporto.booking.pricing.domain.repository;

import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.RateCard;

/**
 * Rate cards, one per category.
 */
public interface RateCards {

    Optional<RateCard> forCategory(String categoryCode);

    void add(RateCard rateCard);
}
