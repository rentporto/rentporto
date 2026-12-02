package pt.rentporto.booking.pricing.application.service;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.pricing.domain.exception.CategoryNotPublishedException;
import pt.rentporto.booking.pricing.domain.exception.RateCardNotFoundException;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.Season;
import pt.rentporto.booking.pricing.domain.repository.PriceLists;
import pt.rentporto.booking.pricing.domain.repository.PublishedCategories;
import pt.rentporto.booking.pricing.domain.repository.RateCards;
import pt.rentporto.booking.pricing.domain.service.PriceListRules;

/**
 * The price list a pricing manager edits. A change applies to the next quotes at once, without a deploy; quotes
 * already issued keep their prices (ADR-32).
 */
@Service
@Transactional
public class PriceListManagement {

    private final PublishedCategories categories;
    private final RateCards rateCards;
    private final PriceLists priceLists;

    PriceListManagement(PublishedCategories categories, RateCards rateCards, PriceLists priceLists) {
        this.categories = categories;
        this.rateCards = rateCards;
        this.priceLists = priceLists;
    }

    /**
     * Records a category the Fleet created or changed, so it can be rated.
     *
     * @param code ACRISS code
     * @param name name of the category
     */
    public void categoryPublished(String code, String name) {
        categories.withCode(code).ifPresentOrElse(
                category -> category.rename(name),
                () -> categories.add(new PublishedCategory(code, name)));
    }

    @Transactional(readOnly = true)
    public RateCard rateCard(String categoryCode) {
        return rateCards.forCategory(categoryCode).orElseThrow(() -> new RateCardNotFoundException(categoryCode));
    }

    /**
     * Sets the daily rate of a category.
     *
     * @param categoryCode ACRISS code
     * @param dailyRate    new rate
     * @return the rate card
     * @throws CategoryNotPublishedException if the Fleet has not published the category
     */
    public RateCard saveRateCard(String categoryCode, Money dailyRate) {
        if (categories.withCode(categoryCode).isEmpty()) {
            throw new CategoryNotPublishedException(categoryCode);
        }
        return rateCards.forCategory(categoryCode)
                .map(rateCard -> {
                    rateCard.change(dailyRate);
                    return rateCard;
                })
                .orElseGet(() -> {
                    RateCard rateCard = new RateCard(categoryCode, dailyRate);
                    rateCards.add(rateCard);
                    return rateCard;
                });
    }

    @Transactional(readOnly = true)
    public List<Season> seasons() {
        return priceLists.seasons();
    }

    public List<Season> replaceSeasons(List<Season> seasons) {
        PriceListRules.checkSeasons(seasons);
        priceLists.replaceSeasons(seasons);
        return priceLists.seasons();
    }

    @Transactional(readOnly = true)
    public List<Fee> fees() {
        return priceLists.fees();
    }

    public List<Fee> replaceFees(List<Fee> fees) {
        PriceListRules.checkUniqueCodes(fees, Fee::code, "fees");
        priceLists.replaceFees(fees);
        return priceLists.fees();
    }

    @Transactional(readOnly = true)
    public List<Extra> extras() {
        return priceLists.extras();
    }

    public List<Extra> replaceExtras(List<Extra> extras) {
        PriceListRules.checkUniqueCodes(extras, Extra::code, "extras");
        priceLists.replaceExtras(extras);
        return priceLists.extras();
    }

    @Transactional(readOnly = true)
    public List<Coverage> coverages() {
        return priceLists.coverages();
    }

    public List<Coverage> replaceCoverages(List<Coverage> coverages) {
        PriceListRules.checkUniqueCodes(coverages, Coverage::code, "coverages");
        priceLists.replaceCoverages(coverages);
        return priceLists.coverages();
    }
}
