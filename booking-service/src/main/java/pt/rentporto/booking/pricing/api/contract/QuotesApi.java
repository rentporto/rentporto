package pt.rentporto.booking.pricing.api.contract;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import pt.rentporto.booking.pricing.api.request.QuoteRequest;
import pt.rentporto.booking.pricing.api.response.QuoteResponse;

/**
 * Quotes.
 */
@Tag(name = "Quotes")
public interface QuotesApi {

    /**
     * Issues a quote for a rental, valid for 15 minutes, with its price lines and its contract terms. Business errors:
     * {@code NO_RATE_FOR_CATEGORY}, {@code UNKNOWN_COVERAGE}, {@code UNKNOWN_EXTRA}, {@code DUPLICATE_CODE}. Public.
     *
     * @param idempotencyKey optional key that makes a repeated request return the same quote
     * @param request        what the customer wants to rent
     * @return the quote with its price lines
     */
    @SecurityRequirements
    @PostMapping("/quotes")
    @ResponseStatus(HttpStatus.CREATED)
    QuoteResponse createQuote(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody QuoteRequest request);

    /**
     * Reads a quote that can still be booked, with the values it was issued with, whatever changed in the price list
     * since. Business errors: {@code QUOTE_NOT_FOUND}, {@code QUOTE_EXPIRED} once it is older than 15 minutes. Public.
     *
     * @param quoteId quote identifier
     * @return the quote with its price lines
     */
    @SecurityRequirements
    @GetMapping("/quotes/{quoteId}")
    QuoteResponse quote(@PathVariable UUID quoteId);
}
