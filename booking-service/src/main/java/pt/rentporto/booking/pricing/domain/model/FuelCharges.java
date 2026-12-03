package pt.rentporto.booking.pricing.domain.model;

import java.util.Objects;

/**
 * What a rental agreement charges when the vehicle is returned with less fuel.
 *
 * @param pricePerLitre price per missing litre
 * @param refuellingFee service fee for refuelling
 */
public record FuelCharges(Money pricePerLitre, Money refuellingFee) {

    public FuelCharges {
        Objects.requireNonNull(pricePerLitre, "pricePerLitre");
        Objects.requireNonNull(refuellingFee, "refuellingFee");
    }
}
