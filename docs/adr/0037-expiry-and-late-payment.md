# ADR-37: Expiry of unpaid reservations and refund of a late payment

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-06, ADR-07, ADR-18, ADR-29, ADR-34, ADR-35, ADR-36; backlog RP-31, RP-39

## Context

A reservation waits 15 minutes for its prepayment (ADR-34). If the payment never arrives, its vehicle must not stay blocked. The payment and the expiry can happen at the same moment, and a payment can complete after the reservation has expired; the customer must then get the money back. The simulated provider always answers within its timeout, so there is no pending charge to cancel (ADR-29).

## Decision

- **Scheduler:** `ReservationExpiryScheduler` runs every `rentporto.reservation.expiry.poll-interval` (30 s by default, in the Config Server), on one replica at a time through the shared lock `reservation-expiry` (ADR-18).
- **Expiry:** each run expires up to 100 reservations still in `PENDING_PAYMENT` after their payment deadline, the oldest first, each in its own transaction:
  - the reservation is locked like the outcome of its payment (ADR-36), so whichever arrives second sees the state the first left;
  - it becomes `EXPIRED`;
  - its capacity is released with the locks of the booking, including the open occupation of a one-way reservation (ADR-35);
  - `ReservationExpired` (reason `PAYMENT_TIMEOUT`) is written to the outbox (ADR-07).
- **Late payment:** a `PaymentCompleted` for an `EXPIRED` reservation does not confirm it. The reservation module publishes the internal event `RefundPayment` for its total, with reason `RESERVATION_EXPIRED`, to the payment module (RP-39). The reservation records when it asked, so a payment delivered twice is refunded once.
- **Testable time:** the expiry service takes the `Clock` and a `TransactionTemplate` in its constructor, so a test builds it with a clock it moves, without changing the clock of the shared test context.

## Alternatives considered

- **A `CancelPayment` command before the expiry** — the provider leaves no pending charge (ADR-29).
- **Expire inside the request that reads the reservation** — a reservation nobody reads would keep its vehicle.
- **`@Scheduled` with ShedLock** — replaced by the shared lock in JPA (ADR-18).

## Consequences

### Positive

- An unpaid reservation frees its vehicle at most one poll interval after its deadline.
- A payment and the expiry never both win, and a late payment is never kept.

### Negative

- A reservation can stay `PENDING_PAYMENT` up to one poll interval after its deadline.
