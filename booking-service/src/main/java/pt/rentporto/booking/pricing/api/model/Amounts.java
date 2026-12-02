package pt.rentporto.booking.pricing.api.model;

import pt.rentporto.events.Money;

/**
 * Translates the amounts of the API, in the shared {@link Money} contract, to and from the amounts of the domain.
 */
public final class Amounts {

    private Amounts() {
    }

    public static pt.rentporto.booking.pricing.domain.model.Money toDomain(Money money) {
        return pt.rentporto.booking.pricing.domain.model.Money.ofCents(money.amountCents());
    }

    public static Money toApi(pt.rentporto.booking.pricing.domain.model.Money money) {
        return Money.ofCents(money.cents());
    }
}
