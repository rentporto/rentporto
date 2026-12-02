# ADR-14: Amounts and rounding

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §1.5, §10.1; backlog RP-23, RP-24

## Context

Prices combine a daily rate, season multipliers, a duration discount, capped extras, coverage, fees and 23% VAT. Without a single rounding rule, the same quote can give totals that differ by one cent between the quote, the reservation and the receipt.

## Decision

- All amounts are stored and exchanged as `Money` in cents (`long amountCents`, currency `EUR`); the domain of the `pricing` module has its own `Money` in cents, translated in the API.
- Intermediate calculations use `BigDecimal`.
- Each price line (rate, season, discount, each extra, coverage, each fee) is rounded once, to the cent, with `RoundingMode.HALF_UP`, in `Money.times`.
- VAT is 23%, computed on the total of the rounded lines (the discount subtracted) and rounded once with `HALF_UP`. The total is that total of the lines plus the VAT.
- The lines of every quote are in `PriceRules`, the same at every station:
  - the rate component: each day at the daily rate times the multiplier of the season it falls in, counted from the day of the pick-up in Lisbon; the days outside any season are one `BASE_RATE` line and the days of each season one `SEASON` line (daily rate × multiplier × days, rounded once);
  - a duration discount of 10% of the rate component, for a rental of 7 days or more, rounded once; it is the only line that is subtracted;
  - each extra: price per day × days, up to its cap, × units;
  - coverage price per day × days;
  - the airport fee, when the pick-up or the return is at an airport station (`rentporto.pricing.airport-stations`);
  - the one-way fee, when the return station differs from the pick-up station;
  - the young driver fee, when the driver is under 25 on the day of the pick-up.
- A fee is charged per day or once per rental, as its `basis` in the price list says.
- The days of a rental are the started 24-hour days, with a tolerance of 59 minutes each, and at least one, as the rental agreement counts them at the return.
- The quote stores every line, so the reservation and the receipt never recalculate.

## Alternatives considered

- **Round only the total** — the lines shown to the customer would not add up to the total.
- **VAT on each line** — each line would carry its own rounding, so the VAT shown could differ by cents from 23% of the sum.
- **Banker's rounding (`HALF_EVEN`)** — less intuitive for customers and for hand-calculated test cases.

## Consequences

### Positive

- Reproducible totals that match the hand-calculated test cases to the cent.
- The same rules at every station; only the airport fee depends on where the rental starts or ends.

### Negative

- Every line must be rounded in the same place, in the `pricing` module of the `booking-service`.
