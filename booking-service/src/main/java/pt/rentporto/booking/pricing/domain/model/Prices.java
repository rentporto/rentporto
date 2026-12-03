package pt.rentporto.booking.pricing.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * The price list as it is when a quote is issued: what the quote needs of it.
 *
 * @param rateCard rate card of the category
 * @param coverage coverage chosen
 * @param fees     fees of the price list
 * @param seasons  seasons of the price list
 * @param extras   extras of the price list
 * @param fuel     what is charged when the vehicle is returned with less fuel
 */
public record Prices(
        RateCard rateCard,
        Coverage coverage,
        List<Fee> fees,
        List<Season> seasons,
        List<Extra> extras,
        FuelCharges fuel) {

    public Prices {
        Objects.requireNonNull(rateCard, "rateCard");
        Objects.requireNonNull(coverage, "coverage");
        Objects.requireNonNull(fuel, "fuel");
        fees = List.copyOf(fees);
        seasons = List.copyOf(seasons);
        extras = List.copyOf(extras);
    }
}
