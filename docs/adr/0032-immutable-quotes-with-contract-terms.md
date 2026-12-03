# ADR-32: Immutable quotes with their contract terms, and their expiry

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-09, ADR-14, ADR-15; backlog RP-25

## Context

A customer gets a quote and books it within 15 minutes. The rental agreement settles the return with the terms agreed at booking (ADR-09): daily rate, extras, coverage, excess, deposit, price per litre and service fee. Rates change every week, so a quote cannot be recalculated from the price list when it is read or booked, and something must decide where the fuel charges, which are not part of the price list, come from. A quote that is read after its validity must say so, so that the client asks for a new one.

## Decision

- A quote is immutable. When it is issued, the `pricing` module stores, in the `pricing` schema:
  - every price line and the VAT (ADR-14);
  - its contract terms: the base daily rate of the category, the extras chosen with their price per day, cap and units, the coverage with its excess and deposit, the price per litre of fuel and the refuelling fee.
- Reading a quote (`GET /quotes/{quoteId}`) returns the stored values, whatever changed in the price list since; nothing is recalculated.
- A quote is valid for 15 minutes after it is issued. From that instant, reading it answers `409 QUOTE_EXPIRED`; a quote that does not exist answers `404 QUOTE_NOT_FOUND`.
- The price per litre and the refuelling fee are settings of the service in the Config Server (`rentporto.pricing.fuel-price-per-litre-cents`, `rentporto.pricing.refuelling-fee-cents`), like the airport stations, so changing them needs no new version.
- Quotes are public, like the catalogue: issuing and reading one needs no token. The quote identifier is a random UUID.
- The extras of the contract terms keep their units, which the event `ContractExtra` does not have; the reservation translates them when it builds `ReservationConfirmed`.

## Alternatives considered

- **Recalculate the quote when it is read** — a price change between the quote and the booking would change what the customer was shown.
- **Fuel charges in the price list, managed by the pricing manager** — needs new endpoints and a new list for two values that change rarely.
- **Answer an expired quote with 410 Gone** — the shared error handling maps the business errors to 404, 409, 422 and 503; an expired quote conflicts with the state of the quote, like a quote already used.
- **Keep the excess and the deposit at the top of the quote as well as in the contract terms** — the same values twice in each response.

## Consequences

### Positive

- A quote shows the customer exactly what the reservation will charge and what the rental agreement will settle with.
- The reservation module reads everything it needs from the quote, without calling the price list.

### Negative

- More columns and a table of extras for each quote, kept even after it expires.
- The fuel charges are changed in the configuration, not through the API.
