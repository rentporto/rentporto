# ADR-32: Price list edited through the API and immutable quotes read by the other modules

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §1.5, §7, §10.2; ADR-09, ADR-14, ADR-15, ADR-31; backlog RP-22, RP-23, RP-24, RP-25

## Context

Pricing changes every week, without a deploy (Proposal §2). The reservation must use exactly the price the customer saw, and the rental must settle with the terms agreed at booking (ADR-09). In the proposal, the reservation-service read the quote with `GET /quotes/{id}` on the pricing-service; now both are modules of the same `booking-service` (ADR-01, ADR-15). Some values of the contract terms, the fuel price and the refuelling fee, are not part of the price list the pricing manager edits.

## Decision

### Price list

- The pricing manager edits the rate cards one by one and replaces the seasons, fees, extras and coverages as a whole (`PUT` of the whole list), in one transaction, so a quote never sees half of a list.
- Pricing only rates the categories the Fleet has published: it keeps their code and name from `VehicleCategoryChanged` (Published Language). A rate for another category gets `422 CATEGORY_NOT_PUBLISHED`.
- Two seasons cannot overlap, and two items of a list cannot have the same code (`422 INVALID_PRICE_LIST`), so each day has one multiplier and each code one price.
- The first migration of the `pricing` schema loads a starting list of fees, extras and coverages. The rates are set per category, once the Fleet publishes it.
- The fuel price per litre, the refuelling fee and the airport stations are settings in `config/booking-service.yml` (`rentporto.pricing`), changed through the Config Server (ADR-19).

### Pricing rules

- `PriceCalculator`, a domain service without Spring, prices a rental with the rules of ADR-14. The airport fee applies when the pick-up or the return is at an airport station, once per rental. The young driver fee applies when the driver is under 25 on the pick-up date. An extra is charged per unit, up to its cap for each unit. A fee missing from the list is not charged.
- The daily rate of the contract terms is the base rate of the category, before seasons and discounts.

### Quotes

- A quote stores its lines, VAT, total and contract terms, and is never priced again: a later change of the price list does not change it.
- It is valid for 15 minutes. `Idempotency-Key` returns the same quote.
- The other modules read a quote through the `PricingApi` named interface (`validQuote`), which fails with `QUOTE_EXPIRED` after 15 minutes. There is no public `GET /quotes/{id}`: the quote is returned in full by `POST /quotes`.

## Alternatives considered

- **Edit each season, fee or extra on its own** — more endpoints, and a quote could be priced between two edits of a list that must be consistent.
- **Fuel price and refuelling fee in the price list** — would need new endpoints that the API contract does not have, for values that change rarely.
- **`GET /quotes/{id}` called by the reservation module through HTTP** — a network call and a second security check inside the same process, against ADR-15.
- **Price again at booking** — a change of the price list between the quote and the booking would change what the customer pays.

## Consequences

### Positive

- A price change applies to the next quote, without a deploy, and never to quotes already issued.
- The rules are tested by hand-calculated cases, without Spring or a database.
- The reservation module depends on one interface of Pricing, which becomes a remote client if the module is split.

### Negative

- Each quote stores a copy of its lines and terms.
- The fuel terms are changed in the configuration, not through the API.
