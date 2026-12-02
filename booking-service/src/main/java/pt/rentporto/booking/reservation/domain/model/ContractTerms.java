package pt.rentporto.booking.reservation.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * Terms of the quote that was booked. They are frozen in the reservation and travel to the rental in
 * {@code ReservationConfirmed} (ADR-09).
 *
 * @param dailyRate         base daily rate of the category
 * @param extras            extras chosen
 * @param coverage          coverage chosen
 * @param excess            maximum the customer pays for damages
 * @param deposit           amount held on the card at pick-up
 * @param fuelPricePerLitre price of each litre missing at the return
 * @param refuellingFee     service fee when fuel is missing
 */
public record ContractTerms(
        Money dailyRate,
        List<ContractExtra> extras,
        String coverage,
        Money excess,
        Money deposit,
        Money fuelPricePerLitre,
        Money refuellingFee) {

    public ContractTerms {
        Objects.requireNonNull(dailyRate, "dailyRate");
        extras = List.copyOf(Objects.requireNonNull(extras, "extras"));
        Objects.requireNonNull(coverage, "coverage");
        Objects.requireNonNull(excess, "excess");
        Objects.requireNonNull(deposit, "deposit");
        Objects.requireNonNull(fuelPricePerLitre, "fuelPricePerLitre");
        Objects.requireNonNull(refuellingFee, "refuellingFee");
    }
}
