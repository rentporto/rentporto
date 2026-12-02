package pt.rentporto.booking.pricing.api.controller;

import java.util.List;
import java.util.function.Function;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.pricing.api.contract.PriceListApi;
import pt.rentporto.booking.pricing.api.model.Amounts;
import pt.rentporto.booking.pricing.api.model.Coverage;
import pt.rentporto.booking.pricing.api.model.Extra;
import pt.rentporto.booking.pricing.api.model.Fee;
import pt.rentporto.booking.pricing.api.model.RateCard;
import pt.rentporto.booking.pricing.api.model.Season;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.exception.CategoryCodeMismatchException;

@RestController
class PriceListController implements PriceListApi {

    private final PriceListManagement priceList;

    PriceListController(PriceListManagement priceList) {
        this.priceList = priceList;
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public RateCard rateCard(String categoryCode) {
        return RateCard.from(priceList.rateCard(categoryCode));
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public RateCard saveRateCard(String categoryCode, RateCard rateCard) {
        if (!categoryCode.equals(rateCard.categoryCode())) {
            throw new CategoryCodeMismatchException(categoryCode, rateCard.categoryCode());
        }
        return RateCard.from(priceList.saveRateCard(categoryCode, Amounts.toDomain(rateCard.dailyRate())));
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Season> seasons() {
        return map(priceList.seasons(), Season::from);
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Season> replaceSeasons(List<Season> seasons) {
        return map(priceList.replaceSeasons(map(seasons, Season::toDomain)), Season::from);
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Fee> fees() {
        return map(priceList.fees(), Fee::from);
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Fee> replaceFees(List<Fee> fees) {
        return map(priceList.replaceFees(map(fees, Fee::toDomain)), Fee::from);
    }

    @Override
    @PreAuthorize("permitAll()")
    public List<Extra> extras() {
        return map(priceList.extras(), Extra::from);
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Extra> replaceExtras(List<Extra> extras) {
        return map(priceList.replaceExtras(map(extras, Extra::toDomain)), Extra::from);
    }

    @Override
    @PreAuthorize("permitAll()")
    public List<Coverage> coverages() {
        return map(priceList.coverages(), Coverage::from);
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Coverage> replaceCoverages(List<Coverage> coverages) {
        return map(priceList.replaceCoverages(map(coverages, Coverage::toDomain)), Coverage::from);
    }

    private static <T, R> List<R> map(List<T> items, Function<T, R> mapper) {
        return items.stream().map(mapper).toList();
    }
}
