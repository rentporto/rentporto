package pt.rentporto.booking.pricing.api.model;

import jakarta.validation.constraints.NotNull;
import pt.rentporto.events.Money;

/**
 * Insurance coverage a customer can choose.
 *
 * @param code        coverage code
 * @param pricePerDay price per 24-hour day
 * @param excess      maximum the customer pays for damages
 * @param deposit     security deposit held on the card at pick-up
 */
public record Coverage(
        @NotNull CoverageCode code, @NotNull Money pricePerDay, @NotNull Money excess, @NotNull Money deposit) {

    public static Coverage from(pt.rentporto.booking.pricing.domain.model.Coverage coverage) {
        return new Coverage(CoverageCode.valueOf(coverage.code().name()), Amounts.toApi(coverage.pricePerDay()),
                Amounts.toApi(coverage.excess()), Amounts.toApi(coverage.deposit()));
    }

    public pt.rentporto.booking.pricing.domain.model.Coverage toDomain() {
        return pt.rentporto.booking.pricing.domain.model.Coverage.of(
                pt.rentporto.booking.pricing.domain.model.CoverageCode.valueOf(code.name()),
                Amounts.toDomain(pricePerDay), Amounts.toDomain(excess), Amounts.toDomain(deposit));
    }
}
