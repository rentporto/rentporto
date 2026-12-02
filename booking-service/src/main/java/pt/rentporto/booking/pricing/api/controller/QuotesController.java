package pt.rentporto.booking.pricing.api.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.pricing.api.contract.QuotesApi;
import pt.rentporto.booking.pricing.api.model.DriverAgeBand;
import pt.rentporto.booking.pricing.api.model.PricingMapping;
import pt.rentporto.booking.pricing.api.model.QuoteLine;
import pt.rentporto.booking.pricing.api.model.QuoteLineType;
import pt.rentporto.booking.pricing.api.request.QuoteRequest;
import pt.rentporto.booking.pricing.api.response.QuoteResponse;
import pt.rentporto.booking.pricing.application.service.Quoting;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.RentalPeriod;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;

@RestController
class QuotesController implements QuotesApi {

    private final Quoting quoting;

    QuotesController(Quoting quoting) {
        this.quoting = quoting;
    }

    @Override
    @PreAuthorize("permitAll()")
    public QuoteResponse createQuote(String idempotencyKey, QuoteRequest request) {
        RentalRequest rental = new RentalRequest(
                request.categoryCode(),
                request.pickupStation(),
                request.returnStation(),
                new RentalPeriod(request.rentalPeriod().pickupAt().toInstant(),
                        request.rentalPeriod().returnAt().toInstant()),
                request.driverBirthDate(),
                request.extras().stream().map(extra -> new ExtraChoice(extra.code(), extra.quantity())).toList(),
                PricingMapping.coverageCode(request.coverage()));
        return response(quoting.issue(rental, idempotencyKey));
    }

    private static QuoteResponse response(Quote quote) {
        return new QuoteResponse(
                quote.id(),
                PricingMapping.utc(quote.expiresAt()),
                quote.categoryCode(),
                quote.pickupStation(),
                quote.returnStation(),
                new pt.rentporto.events.RentalPeriod(PricingMapping.utc(quote.period().pickupAt()),
                        PricingMapping.utc(quote.period().returnAt())),
                quote.rentalDays(),
                DriverAgeBand.valueOf(quote.driverAgeBand().name()),
                quote.lines().stream()
                        .map(line -> new QuoteLine(QuoteLineType.valueOf(line.type().name()), line.description(),
                                PricingMapping.money(line.amount())))
                        .toList(),
                PricingMapping.money(quote.vat()),
                PricingMapping.money(quote.total()),
                PricingMapping.money(quote.terms().excess()),
                PricingMapping.money(quote.terms().deposit()));
    }
}
