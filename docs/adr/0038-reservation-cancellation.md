# ADR-38: Cancellation of a reservation and its fee

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §1.5; ADR-06, ADR-07, ADR-14, ADR-29, ADR-32, ADR-35, ADR-36, ADR-37; backlog RP-32, RP-39

## Context

A customer, or an agent at the desk, cancels a reservation. The policy of the proposal is free cancellation up to 48 hours before the pick-up, and the amount of one day after that; the rest is refunded. The cancellation must free the vehicle, refund the payment and tell the other services, and it can happen at the same time as the outcome of the payment or the expiry.

## Decision

- **What can be cancelled:** only a `CONFIRMED` reservation whose pick-up time has not come. Any other state (`PENDING_PAYMENT`, `PAYMENT_FAILED`, `EXPIRED`, `CANCELLED`, `NO_SHOW`, `FULFILLED`), or a pick-up time already reached, answers `409 RESERVATION_NOT_CANCELLABLE`. A reservation of another customer answers `404 RESERVATION_NOT_FOUND`, like reading it; an agent cancels any reservation. *Replaced by ADR-40: it answers `403 RESERVATION_NOT_OWNED`.*
- **Fee:** zero when the cancellation is at most 48 hours before the pick-up instant, 48 hours included. After that, the price of one day: the total of the quote, VAT included, divided by its days, rounded once with `HALF_UP` (ADR-14), and never more than the total. The `pricing` module computes it from the immutable quote (`PricingApi.oneDayCents`, ADR-32).
- **Saga:** in one transaction, with the reservation locked like the outcome of its payment and its expiry (ADR-36, ADR-37):
  - it becomes `CANCELLED` with its fee, its refund, its optional reason (at most 500 characters) and when;
  - its capacity is released, including the open occupation of a one-way reservation (ADR-35);
  - when the refund is above zero, the internal event `RefundPayment` (reason `RESERVATION_CANCELLED`) asks the payment module to refund it (RP-39);
  - `ReservationCancelled` with the fee and the refund is written to the outbox (ADR-07).
- **Payment to refund:** the reservation keeps the payment that charged it when it is confirmed, so the refund names it.
- **Answer:** `202 Accepted` with the reservation already `CANCELLED`, its fee and its refund, and a `Location` header to follow it; the refund itself is made by the payment module.

## Alternatives considered

- **One day as the base daily rate of the category** — leaves out the season, the extras, the coverage and the VAT that the customer paid for each day.
- **Let a reservation in `PENDING_PAYMENT` be cancelled** — the charge can still complete after it, and would need to be refunded as a late payment; the customer waits at most 15 minutes for the outcome.
- **Release the capacity only after the refund** — the vehicle stays blocked while the provider answers, for a reservation nobody will pick up.

## Consequences

### Positive

- The fee follows the same rounding as the quote, and the customer can check it against the total and the days.
- The cancellation, the release of the vehicle, the request to refund and its message are committed together, or none.

### Negative

- Reservations confirmed before this change have no payment recorded; their refund names only the reservation.
- A one-day rental cancelled late refunds nothing.
