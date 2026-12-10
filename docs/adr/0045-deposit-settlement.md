# ADR-45: Settling the deposit at the return

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-07, ADR-29, ADR-31, ADR-42, ADR-43, ADR-44; backlog RP-41, RP-46, RP-47

## Context

When a rental is returned, or its agreement discarded, the rental-service sends `SettleDeposit` to the `payment.settle-deposit` queue with what the customer owes; zero when the agreement is discarded. It waits for `DepositSettled` on `payment.deposit-settled` to close the agreement (RP-46, RP-47). What is due may be below the deposit held at pick-up (ADR-44), or above it. The provider can decline the charge above the deposit (`card_no_extra`), or not answer. The message can be delivered more than once.

## Decision

- **Two payments settle a deposit,** each naming it (`settles`), at most one of each per deposit (unique indexes):
  - a `CAPTURE` of what is due up to the deposit, which releases the rest (`released_cents`). It may be zero, which releases the whole deposit; the amount check of the table allows zero for a capture only.
  - an `EXTRA_CHARGE` of what is due above the deposit, to the same card, only when there is something above it.
- **Out of the transaction of the message:** `SettleDeposit` is consumed once per message (ADR-07). Its handler only publishes the internal `DepositSettlementRequested`, recorded in the event publication registry with the message. An asynchronous transactional event listener settles the deposit after the commit, outside any transaction, so no connection waits for the provider (ADR-42).
- **The settlement:**
  - With the deposit locked, the capture and the charge are stored as `PENDING`. A capture or a charge already stored is not stored again, whatever the amount of a later request.
  - Each one is sent to the provider through the bulkhead, the timeout and the circuit breaker, and its answer is recorded in a new transaction.
  - Once both have an answer, approved or declined, the deposit is marked settled (`settled_at`), and `DepositSettled` goes to the outbox once.
  - `DepositSettled` carries what was captured and charged, what was released, and what is still owed. A declined charge above the deposit leaves its amount outstanding. A declined capture leaves its amount outstanding and releases the deposit.
- **No answer:** the capture or charge becomes `FAILED` with `PROVIDER_UNAVAILABLE`, and the listener throws, so the request stays incomplete in the registry. When the request is delivered again, it is set back to `PENDING` and sent again; nothing is published until then (ADR-43).
- **Ignored and logged:** a deposit that does not exist, is not held, or belongs to another rental; a deposit already settled.

## Alternatives considered

- **Call the provider in the handler of the message** — the transaction of the message would hold a connection for up to the timeout of each call, and a failed call would roll back the record of the message.
- **Release the rest with a call of its own** — the simulated provider captures part of a hold and releases the rest in one call, as real providers do.
- **Publish `DepositSettled` with the charge above the deposit unanswered** — the rental-service would close the agreement with an amount owed that may still be charged.

## Consequences

### Positive

- The customer is charged what is due once, whatever the deliveries, and the rest of the deposit is released at once.
- The rental-service learns what is still owed when the card declines the difference.

### Negative

- A capture or charge left unanswered waits for the next restart to be sent again, and the agreement stays open until then.
- If the service stops during a call, the payment stays `PENDING` and is not sent again; a real provider would need an idempotency key per payment.
