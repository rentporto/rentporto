package pt.rentporto.booking.pricing.api.model;

import jakarta.validation.constraints.NotNull;
import pt.rentporto.events.Money;

/**
 * Fee added to a quote when it applies, e.g. at the airport or on a one-way rental.
 *
 * @param code   fee code
 * @param amount amount charged
 * @param per    whether the amount is charged per day or once per rental
 */
public record Fee(@NotNull FeeCode code, @NotNull Money amount, @NotNull FeeBasis per) {

    public static Fee from(pt.rentporto.booking.pricing.domain.model.Fee fee) {
        return new Fee(FeeCode.valueOf(fee.code().name()), Amounts.toApi(fee.amount()),
                FeeBasis.valueOf(fee.basis().name()));
    }

    public pt.rentporto.booking.pricing.domain.model.Fee toDomain() {
        return pt.rentporto.booking.pricing.domain.model.Fee.of(
                pt.rentporto.booking.pricing.domain.model.FeeCode.valueOf(code.name()),
                Amounts.toDomain(amount),
                pt.rentporto.booking.pricing.domain.model.FeeBasis.valueOf(per.name()));
    }
}
