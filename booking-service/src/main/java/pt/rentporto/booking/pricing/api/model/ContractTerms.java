package pt.rentporto.booking.pricing.api.model;

import java.util.List;
import pt.rentporto.events.Money;

/**
 * Conditions of the rental frozen in a quote; the reservation carries them to the rental agreement, which settles the
 * return with them.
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

    public static ContractTerms from(pt.rentporto.booking.pricing.domain.model.ContractTerms terms) {
        return new ContractTerms(
                Amounts.toApi(terms.dailyRate()),
                terms.extras().stream().map(ContractExtra::from).toList(),
                CoverageCode.valueOf(terms.coverage().name()),
                Amounts.toApi(terms.excess()),
                Amounts.toApi(terms.deposit()),
                Amounts.toApi(terms.fuelPricePerLitre()),
                Amounts.toApi(terms.refuellingFee()));
    }
}
