# ADR-43: Refunding the prepayment of a reservation

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-07, ADR-29, ADR-31, ADR-37, ADR-38, ADR-39, ADR-42; backlog RP-39, RP-48

## Context

The reservation module asks for a refund with `RefundPayment` in three cases: a reservation cancelled (ADR-38), a no-show (ADR-39), and a payment completed after the reservation expired (ADR-37). The amount is all of the prepayment or part of it. The request can be delivered more than once (ADR-31), and a prepayment must never be refunded twice. There is no `CancelPayment`: the charge always ends within the timeout, so it is never left pending to cancel (ADR-29, ADR-42).

## Decision

- **A refund is a payment** of type `REFUND`, in `payment.payments`. It names the prepayment it gives back (`refund_of`) and why (`refund_reason`). It goes to the card of the prepayment, with the reference the provider gave the charge.
- **One refund per prepayment:** a unique index on `refund_of` for the refunds. The refund is inserted as `PENDING` with `ON CONFLICT DO NOTHING`, in its own transaction, before the provider is called. A request delivered again, even at the same instant, refunds nothing more.
- **Like the charge (ADR-42):**
  - an asynchronous transactional event listener, after the commit and outside any transaction;
  - the provider is called through the bulkhead, the timeout and the `payment-provider` circuit breaker;
  - the outcome is recorded in a new transaction. Approved: `SUCCEEDED` with the reference of the provider, and `PaymentRefunded` goes on `payment.refunded` through the outbox, for the email to the customer (ADR-07). Otherwise: `FAILED` with the reason.
- **No answer from the provider:** the refund is `FAILED` with `PROVIDER_UNAVAILABLE`, and the listener throws, so the request stays incomplete in the event publication registry. When it is delivered again, on the restart of the service, the same refund is set back to `PENDING` and sent again. A refund the provider declined is not sent again.
- **Requests that cannot be honoured are ignored and logged:** no prepayment that succeeded, a prepayment of another reservation, or an amount that is zero or above the prepayment. When the request carries no payment, the prepayment of the reservation is used.

## Alternatives considered

- **Several refunds per prepayment, up to its amount** — no case asks for a second refund of the same prepayment, and telling a second request from a repeated one would need a key in `RefundPayment`.
- **Retry a refund at once, in the listener** — no retries on the provider (ADR-29); a provider that does not answer gets the circuit breaker, not more calls.
- **A scheduler that resends the unanswered refunds** — the registry already resends what did not complete, and with the simulated provider a refund always gets an answer within the timeout unless the circuit breaker is open.

## Consequences

### Positive

- The customer is refunded once, whatever the deliveries of the request, and is told by email.
- The refunds sit next to the charges, so the payments of a reservation are read in one table.

### Negative

- A refund left unanswered waits for the next restart to be sent again.
- If the service stops between the call and the record of the outcome, the refund stays `PENDING` and is not sent again; with a real provider it would need an idempotency key per refund.
