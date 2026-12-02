package pt.rentporto.booking.pricing.api.controller;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.pricing.api.contract.PriceListApi;
import pt.rentporto.booking.pricing.api.model.Coverage;
import pt.rentporto.booking.pricing.api.model.CoverageCode;
import pt.rentporto.booking.pricing.api.model.Extra;
import pt.rentporto.booking.pricing.api.model.Fee;
import pt.rentporto.booking.pricing.api.model.FeeBasis;
import pt.rentporto.booking.pricing.api.model.FeeCode;
import pt.rentporto.booking.pricing.api.model.PricingMapping;
import pt.rentporto.booking.pricing.api.model.RateCard;
import pt.rentporto.booking.pricing.api.model.Season;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.exception.InvalidPriceListException;

@RestController
class PriceListController implements PriceListApi {

    private final PriceListManagement priceList;

    PriceListController(PriceListManagement priceList) {
        this.priceList = priceList;
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public RateCard rateCard(String categoryCode) {
        return rateCard(priceList.rateCard(categoryCode));
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public RateCard saveRateCard(String categoryCode, RateCard rateCard) {
        if (!categoryCode.equals(rateCard.categoryCode())) {
            throw new InvalidPriceListException("The category of the rate card must be the one of the path");
        }
        return rateCard(priceList.saveRateCard(categoryCode, PricingMapping.money(rateCard.dailyRate())));
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Season> seasons() {
        return priceList.seasons().stream().map(PriceListController::season).toList();
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Season> replaceSeasons(List<Season> seasons) {
        return priceList.replaceSeasons(seasons.stream()
                        .map(season -> new pt.rentporto.booking.pricing.domain.model.Season(
                                season.name(), season.from(), season.to(), season.multiplier()))
                        .toList())
                .stream().map(PriceListController::season).toList();
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Fee> fees() {
        return priceList.fees().stream().map(PriceListController::fee).toList();
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Fee> replaceFees(List<Fee> fees) {
        return priceList.replaceFees(fees.stream()
                        .map(fee -> new pt.rentporto.booking.pricing.domain.model.Fee(
                                pt.rentporto.booking.pricing.domain.model.FeeCode.valueOf(fee.code().name()),
                                PricingMapping.money(fee.amount()),
                                pt.rentporto.booking.pricing.domain.model.FeeBasis.valueOf(fee.per().name())))
                        .toList())
                .stream().map(PriceListController::fee).toList();
    }

    @Override
    @PreAuthorize("permitAll()")
    public List<Extra> extras() {
        return priceList.extras().stream().map(PriceListController::extra).toList();
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Extra> replaceExtras(List<Extra> extras) {
        return priceList.replaceExtras(extras.stream()
                        .map(extra -> new pt.rentporto.booking.pricing.domain.model.Extra(extra.code(), extra.name(),
                                PricingMapping.money(extra.pricePerDay()), PricingMapping.money(extra.cap())))
                        .toList())
                .stream().map(PriceListController::extra).toList();
    }

    @Override
    @PreAuthorize("permitAll()")
    public List<Coverage> coverages() {
        return priceList.coverages().stream().map(PriceListController::coverage).toList();
    }

    @Override
    @PreAuthorize("hasRole('PRICING_MANAGER')")
    public List<Coverage> replaceCoverages(List<Coverage> coverages) {
        return priceList.replaceCoverages(coverages.stream()
                        .map(coverage -> new pt.rentporto.booking.pricing.domain.model.Coverage(
                                PricingMapping.coverageCode(coverage.code()),
                                PricingMapping.money(coverage.pricePerDay()),
                                PricingMapping.money(coverage.excess()),
                                PricingMapping.money(coverage.deposit())))
                        .toList())
                .stream().map(PriceListController::coverage).toList();
    }

    private static RateCard rateCard(pt.rentporto.booking.pricing.domain.model.RateCard rateCard) {
        return new RateCard(rateCard.categoryCode(), PricingMapping.money(rateCard.dailyRate()));
    }

    private static Season season(pt.rentporto.booking.pricing.domain.model.Season season) {
        return new Season(season.name(), season.firstDay(), season.lastDay(), season.multiplier());
    }

    private static Fee fee(pt.rentporto.booking.pricing.domain.model.Fee fee) {
        return new Fee(FeeCode.valueOf(fee.code().name()), PricingMapping.money(fee.amount()),
                FeeBasis.valueOf(fee.per().name()));
    }

    private static Extra extra(pt.rentporto.booking.pricing.domain.model.Extra extra) {
        return new Extra(extra.code(), extra.name(), PricingMapping.money(extra.pricePerDay()),
                PricingMapping.money(extra.cap()));
    }

    private static Coverage coverage(pt.rentporto.booking.pricing.domain.model.Coverage coverage) {
        return new Coverage(CoverageCode.valueOf(coverage.code().name()), PricingMapping.money(coverage.pricePerDay()),
                PricingMapping.money(coverage.excess()), PricingMapping.money(coverage.deposit()));
    }
}
