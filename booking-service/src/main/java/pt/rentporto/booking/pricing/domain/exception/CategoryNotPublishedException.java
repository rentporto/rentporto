package pt.rentporto.booking.pricing.domain.exception;

import pt.rentporto.web.error.BusinessException;

/**
 * A rate for a category the Fleet has not published.
 */
public class CategoryNotPublishedException extends BusinessException {

    public CategoryNotPublishedException(String categoryCode) {
        super("CATEGORY_NOT_PUBLISHED", Category.UNPROCESSABLE, "The Fleet has not published the category " + categoryCode);
    }
}
