package pt.rentporto.booking.pricing.application.service;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.pricing.domain.exception.DuplicateCodeException;
import pt.rentporto.booking.pricing.domain.exception.OverlappingSeasonsException;
import pt.rentporto.booking.pricing.domain.exception.RateCardNotFoundException;
import pt.rentporto.booking.pricing.domain.exception.UnknownCategoryException;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.PriceListEntry;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.Season;
import pt.rentporto.booking.pricing.domain.repository.PriceList;
import pt.rentporto.booking.pricing.domain.repository.PublishedCategories;
import pt.rentporto.booking.pricing.domain.repository.RateCards;

/**
 * Rate cards, seasons, fees, extras and coverages, changed by the pricing manager without reinstalling the system.
 * Quotes read them when they are issued, so a change applies to the next quote.
 */
@Service
public class PriceListManagement {

    private final PublishedCategories categories;
    private final RateCards rateCards;
    private final PriceList priceList;
    private final Clock clock;

    PriceListManagement(PublishedCategories categories, RateCards rateCards, PriceList priceList, Clock clock) {
        this.categories = categories;
        this.rateCards = rateCards;
        this.priceList = priceList;
        this.clock = clock;
    }

    /**
     * Reads the rate card of a category.
     *
     * @param categoryCode ACRISS code
     * @return the rate card
     * @throws RateCardNotFoundException if the category has no rate card
     */
    @Transactional(readOnly = true)
    public RateCard rateCard(String categoryCode) {
        return rateCards.of(categoryCode).orElseThrow(() -> new RateCardNotFoundException(categoryCode));
    }

    /**
     * Sets the daily rate of a category published by the Fleet, creating its rate card the first time.
     *
     * @param categoryCode ACRISS code
     * @param dailyRate    price per 24-hour day
     * @return the rate card
     * @throws UnknownCategoryException if the Fleet has not published the category
     */
    @Transactional
    public RateCard saveRateCard(String categoryCode, Money dailyRate) {
        PublishedCategory category = categories.lockWithCode(categoryCode)
                .orElseThrow(() -> new UnknownCategoryException(categoryCode));
        RateCard rateCard = rateCards.of(categoryCode)
                .map(existing -> {
                    existing.change(dailyRate, clock.instant());
                    return existing;
                })
                .orElseGet(() -> RateCard.create(category, dailyRate, clock.instant()));
        rateCards.save(rateCard);
        return rateCard;
    }

    @Transactional(readOnly = true)
    public List<Season> seasons() {
        return priceList.seasons();
    }

    /**
     * Replaces the seasons.
     *
     * @param seasons the new seasons
     * @return the stored seasons
     * @throws OverlappingSeasonsException if two seasons share a day
     */
    @Transactional
    public List<Season> replaceSeasons(List<Season> seasons) {
        Season.requireNoOverlap(seasons);
        priceList.replaceSeasons(seasons);
        return priceList.seasons();
    }

    @Transactional(readOnly = true)
    public List<Fee> fees() {
        return priceList.fees();
    }

    /**
     * Replaces the fees.
     *
     * @param fees the new fees
     * @return the stored fees
     * @throws DuplicateCodeException if a fee appears twice
     */
    @Transactional
    public List<Fee> replaceFees(List<Fee> fees) {
        PriceListEntry.requireUniqueCodes(fees);
        priceList.replaceFees(fees);
        return priceList.fees();
    }

    @Transactional(readOnly = true)
    public List<Extra> extras() {
        return priceList.extras();
    }

    /**
     * Replaces the extras.
     *
     * @param extras the new extras
     * @return the stored extras
     * @throws DuplicateCodeException if an extra appears twice
     */
    @Transactional
    public List<Extra> replaceExtras(List<Extra> extras) {
        PriceListEntry.requireUniqueCodes(extras);
        priceList.replaceExtras(extras);
        return priceList.extras();
    }

    @Transactional(readOnly = true)
    public List<Coverage> coverages() {
        return priceList.coverages();
    }

    /**
     * Replaces the coverages.
     *
     * @param coverages the new coverages
     * @return the stored coverages
     * @throws DuplicateCodeException if a coverage appears twice
     */
    @Transactional
    public List<Coverage> replaceCoverages(List<Coverage> coverages) {
        PriceListEntry.requireUniqueCodes(coverages);
        priceList.replaceCoverages(coverages);
        return priceList.coverages();
    }
}
