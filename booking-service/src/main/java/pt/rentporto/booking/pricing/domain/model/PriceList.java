package pt.rentporto.booking.pricing.domain.model;

import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.exception.NotInPriceListException;

/**
 * Everything a quote of one category is priced with, read in the same transaction.
 *
 * @param rateCard  rate of the category
 * @param fees      fees; a fee that is missing is not charged
 * @param coverages coverages a customer can choose
 * @param settings  airport stations
 */
public record PriceList(
        RateCard rateCard,
        List<Fee> fees,
        List<Coverage> coverages,
        PricingSettings settings) {

    public Optional<Fee> fee(FeeCode code) {
        return fees.stream().filter(fee -> fee.code() == code).findFirst();
    }

    public Coverage coverage(CoverageCode code) {
        return coverages.stream().filter(coverage -> coverage.code() == code).findFirst()
                .orElseThrow(() -> new NotInPriceListException("coverage " + code));
    }
}
