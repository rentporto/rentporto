package pt.rentporto.booking.pricing.api.model;

import pt.rentporto.events.Money;

/**
 * Extra chosen in a quote, at the price agreed when the quote was issued.
 *
 * @param code        extra code, e.g. {@code CHILD_SEAT}
 * @param pricePerDay price per 24-hour day
 * @param cap         maximum charged per unit for the whole rental
 * @param quantity    how many units
 */
public record ContractExtra(String code, Money pricePerDay, Money cap, int quantity) {

    public static ContractExtra from(pt.rentporto.booking.pricing.domain.model.ContractExtra extra) {
        return new ContractExtra(extra.code(), Amounts.toApi(extra.pricePerDay()), Amounts.toApi(extra.cap()),
                extra.quantity());
    }
}
