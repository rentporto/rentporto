package pt.rentporto.booking.pricing.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.exception.NotInPriceListException;

/**
 * Everything a quote of one category is priced with, read in the same transaction.
 *
 * @param rateCard  rate of the category
 * @param seasons   seasons, which do not overlap
 * @param fees      fees; a fee that is missing is not charged
 * @param extras    extras a customer can choose
 * @param coverages coverages a customer can choose
 * @param settings  airport stations and fuel terms
 */
public record PriceList(
        RateCard rateCard,
        List<Season> seasons,
        List<Fee> fees,
        List<Extra> extras,
        List<Coverage> coverages,
        PricingSettings settings) {

    public Optional<Season> seasonOf(LocalDate date) {
        return seasons.stream().filter(season -> season.covers(date)).findFirst();
    }

    public Optional<Fee> fee(FeeCode code) {
        return fees.stream().filter(fee -> fee.code() == code).findFirst();
    }

    public Extra extra(String code) {
        return extras.stream().filter(extra -> extra.code().equals(code)).findFirst()
                .orElseThrow(() -> new NotInPriceListException("extra " + code));
    }

    public Coverage coverage(CoverageCode code) {
        return coverages.stream().filter(coverage -> coverage.code() == code).findFirst()
                .orElseThrow(() -> new NotInPriceListException("coverage " + code));
    }
}
