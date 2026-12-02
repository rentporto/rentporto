package pt.rentporto.booking.pricing.api.model;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import pt.rentporto.booking.pricing.domain.model.Money;

/**
 * Translates the amounts and codes of the API into those of the domain, and back.
 */
public final class PricingMapping {

    private PricingMapping() {
    }

    public static Money money(pt.rentporto.events.Money money) {
        return Money.ofCents(money.amountCents());
    }

    public static pt.rentporto.events.Money money(Money money) {
        return pt.rentporto.events.Money.ofCents(money.cents());
    }

    public static pt.rentporto.booking.pricing.domain.model.CoverageCode coverageCode(CoverageCode code) {
        return pt.rentporto.booking.pricing.domain.model.CoverageCode.valueOf(code.name());
    }

    public static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
