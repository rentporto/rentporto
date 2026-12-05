# ADR-36: Completing the reservation saga with the outcome of the payment

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-06, ADR-07, ADR-09, ADR-15, ADR-29, ADR-31, ADR-32, ADR-34, ADR-35; backlog RP-30, RP-37

## Context

After the reservation is created in `PENDING_PAYMENT` (ADR-34), the payment module charges it and publishes the internal event `PaymentCompleted` or `PaymentFailed` (ADR-29). The reservation module must then confirm the reservation and tell the other services, with the contract terms frozen at booking (ADR-09), or free its vehicle. Internal events can be delivered more than once, because the event publication registry resubmits those whose listener did not complete (ADR-31). The reservation module publishes the charge request and listens to its outcome, while the payment module does the opposite: if each module owned the events it publishes, the two modules would depend on each other in a cycle, which `ApplicationModules.verify()` rejects.

## Decision

- **Events owned by the payment module:** `ReservationPaymentRequested` (the `ChargePayment` of the saga), `PaymentCompleted` and `PaymentFailed` are the `events` named interface of the `payment` module. The reservation module publishes the first and listens to the other two, so it depends on the payment module, and the payment module on no other module.
- **Listener:** the reservation module receives the outcome with `@ApplicationModuleListener`, after the commit of the payment, in its own transaction. The reservation is locked (`SELECT … FOR UPDATE`) while an outcome is applied.
- **`PaymentCompleted`:** a reservation still in `PENDING_PAYMENT` becomes `CONFIRMED`. In the same transaction, `ReservationConfirmed` is written to the outbox (ADR-07) with the contract terms of the immutable quote, read through `PricingApi.contractTerms` (ADR-32).
- **`PaymentFailed`:** a reservation still in `PENDING_PAYMENT` becomes `PAYMENT_FAILED`. Its capacity is released with the locks of the booking: the capacity of the station and category, then its days in ascending order. A round trip frees the days of its period; a one-way reservation frees its open occupation (ADR-35).
- **Idempotency:** only a reservation in `PENDING_PAYMENT` changes. An outcome delivered twice, or arriving in another state, changes nothing and publishes nothing; the case of an expired reservation is handled by RP-31.
- **Extras in `ReservationConfirmed`:** its `ContractExtra` has no quantity, so an extra with several units goes once per unit, each with its price per day and cap, which is how the rental agreement charges them.

## Alternatives considered

- **Each module owns the events it publishes** — the modules depend on each other in a cycle.
- **Put the events in the `shared` module** — `shared` holds configuration and no business concepts (ADR-31).
- **Copy the contract terms into the reservation at booking** — duplicates what the immutable quote already keeps (ADR-34).
- **Add a quantity to `ContractExtra`** — changes the message contract of the rental-service for something one entry per unit already expresses.

## Consequences

### Positive

- The confirmation and its message are committed together, or neither.
- Duplicated outcomes are harmless.

### Negative

- The reservation module reads the quote again when it confirms; the quote must never be deleted.
- The payment module must publish exactly one outcome per charge (RP-37).
