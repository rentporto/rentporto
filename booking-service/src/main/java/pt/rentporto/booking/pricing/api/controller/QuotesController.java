package pt.rentporto.booking.pricing.api.controller;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import pt.rentporto.booking.pricing.api.contract.QuotesApi;
import pt.rentporto.booking.pricing.api.request.QuoteRequest;
import pt.rentporto.booking.pricing.api.response.QuoteResponse;
import pt.rentporto.booking.pricing.application.service.Quoting;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.ExtraChoice;

@RestController
class QuotesController implements QuotesApi {

    private final Quoting quoting;

    QuotesController(Quoting quoting) {
        this.quoting = quoting;
    }

    @Override
    @PreAuthorize("permitAll()")
    public QuoteResponse createQuote(String idempotencyKey, QuoteRequest request) {
        return QuoteResponse.from(quoting.quote(
                idempotencyKey,
                request.categoryCode(),
                request.pickupStation(),
                request.returnStation(),
                request.rentalPeriod().pickupAt().toInstant(),
                request.rentalPeriod().returnAt().toInstant(),
                request.driverBirthDate(),
                CoverageCode.valueOf(request.coverage().name()),
                request.extras().stream()
                        .map(extra -> new ExtraChoice(extra.code(), extra.quantity()))
                        .toList()));
    }

    @Override
    @PreAuthorize("permitAll()")
    public QuoteResponse quote(UUID quoteId) {
        return QuoteResponse.from(quoting.validQuote(quoteId));
    }
}
