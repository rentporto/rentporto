package pt.rentporto.booking.pricing.application.service;

import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.repository.PublishedCategories;

/**
 * Keeps the categories the Fleet publishes, so that a rate can only be set for one of them.
 */
@Service
public class FleetCategories {

    private final PublishedCategories categories;

    FleetCategories(PublishedCategories categories) {
        this.categories = categories;
    }

    /**
     * Records a category the Fleet created or changed. A change older than the one already recorded is ignored.
     *
     * @param code      ACRISS code
     * @param name      name of the category
     * @param changedAt when the Fleet changed it
     */
    @Transactional
    public void categoryChanged(String code, String name, Instant changedAt) {
        categories.withCode(code).ifPresentOrElse(
                category -> category.change(name, changedAt),
                () -> categories.add(PublishedCategory.publish(code, name, changedAt)));
    }
}
