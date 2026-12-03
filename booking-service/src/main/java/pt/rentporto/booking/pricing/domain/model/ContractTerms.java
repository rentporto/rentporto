package pt.rentporto.booking.pricing.domain.model;

import java.util.List;

/**
 * Conditions of the rental frozen in a quote, which the reservation carries to the rental agreement (ADR-09).
 *
 * @param dailyRate         base daily rate of the category, before seasons and discounts
 * @param extras            extras chosen, possibly none
 * @param coverage          coverage chosen
 * @param excess            maximum the customer pays for damages
 * @param deposit           security deposit held on the card at pick-up
 * @param fuelPricePerLitre price charged per missing litre of fuel
 * @param refuellingFee     service fee charged when the vehicle is returned with less fuel
 */
public record ContractTerms(
        Money dailyRate,
        List<ContractExtra> extras,
        CoverageCode coverage,
        Money excess,
        Money deposit,
        Money fuelPricePerLitre,
        Money refuellingFee) {

    public ContractTerms {
        extras = List.copyOf(extras);
    }
}
