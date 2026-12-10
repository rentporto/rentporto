# ADR-44: Holding the security deposit at pick-up

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-02, ADR-22, ADR-29, ADR-41, ADR-42; backlog RP-40, RP-41, RP-45

## Context

At pick-up the rental-service holds the security deposit before assigning a vehicle, with `POST /internal/deposits` and the token of the agent (ADR-22). It sends the key `deposit-{rentalId}`, turns a 422 `DEPOSIT_DECLINED` into a refused pick-up, and any other error into "try again" (RP-45). The customer waits at the counter, so the call is synchronous, and the provider can be slow (`card_slow`). The hold is simulated and does not expire (ADR-29). The payment module knows no reservation, only its payments (ADR-36).

## Decision

- **A deposit is a payment** of type `DEPOSIT`, in `payment.payments`, with the rental (`rental_id`), the idempotency key (`idempotency_key`) and when it was last sent to the provider (`attempted_at`). It is held on the card of the prepayment of the reservation; `SUCCEEDED` means held, shown as `AUTHORIZED`.
- **A paid reservation:** the reservation must have a prepayment that succeeded and has no refund, otherwise 409 `RESERVATION_NOT_PAID`. An amount that is not positive gets 422 `DEPOSIT_AMOUNT_INVALID`.
- **Once per key:** a unique index on the reservation and the key of the deposits. The deposit is inserted as `PENDING` with `ON CONFLICT DO NOTHING` before the provider is called. A request repeated with the same key:
  - gets the deposit already held, with the same `depositId`;
  - sends again the deposit that was declined or got no answer, so the agent can try again;
  - sends again a deposit still `PENDING` after the timeout of the calls, abandoned when the service stopped during its call;
  - otherwise, while the first request waits for the provider, gets 503 `PROVIDER_UNAVAILABLE`.
  - A request without a key holds a new deposit each time.
- **Like the charge (ADR-42),** the provider is called outside any transaction, through the bulkhead, the timeout (5 s) and the `payment-provider` circuit breaker, and the outcome is recorded in a new transaction. Declined: 422 `DEPOSIT_DECLINED`. No answer: 503 `PROVIDER_UNAVAILABLE`.
- **Tests:** a reservation paid with `card_declined` or `card_slow` cannot exist end to end, since its charge fails. The tests store a prepayment that succeeded with that card, as a card that stopped approving after the booking would.

## Alternatives considered

- **One deposit per rental, whatever the key** — the rental-service already sends one key per rental, and the key is what the contract promises.
- **Ask the reservation module whether the reservation is confirmed** — the payment module would depend on it; a prepayment that succeeded and was not refunded says the same.
- **Return the failed deposit to a repeated request** — the agent could never try again after the provider was slow.

## Consequences

### Positive

- The counter gets an answer within the timeout, and a refused card never leaves a vehicle assigned.
- Retries of the rental-service never hold a deposit twice.

### Negative

- A deposit held with a key of one reservation and asked again with a different amount returns the first amount.
- The hold never expires; it is captured or released when the rental is settled (RP-41).
