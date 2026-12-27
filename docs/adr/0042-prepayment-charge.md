# ADR-42: Charging the prepayment of a reservation

- **Status:** Accepted
- **Date:** 2026-12-08
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-02, ADR-06, ADR-07, ADR-26, ADR-29, ADR-31, ADR-36, ADR-41; backlog RP-37, RP-53

## Context

A reservation is created in `PENDING_PAYMENT` and asks the payment module to charge it with `ReservationPaymentRequested` (ADR-06, ADR-36). The charge goes to the simulated provider through its port (ADR-41). The provider can be slow (`card_slow`), and a slow provider must not take the threads or the database connections of search and quotes (ADR-02). The request can be delivered more than once, since the event publication registry resubmits what did not complete (ADR-31), and a reservation must never be charged twice.

## Decision

- **After the commit, outside any transaction:** the payment module handles `ReservationPaymentRequested` with an asynchronous transactional event listener, so the booking answers at once and no database connection waits for the provider. The registry keeps the request until the charge ends.
- **One prepayment per reservation:** a unique index on the reservation of a `PREPAYMENT`, in the `payment` schema. The payment is inserted as `PENDING` with `ON CONFLICT DO NOTHING`, in its own transaction, before the provider is called. A request delivered again, even at the same instant, finds it and charges nothing.
- **The call:** the provider is called through the `ProviderCalls` port:
  - a bulkhead of its own: `rentporto.payment.provider.threads` threads (10) and a queue of `queue` (20), where one more call is refused at once;
  - a timeout of `timeout` (5 s), after which the call is abandoned and its thread interrupted;
  - the `payment-provider` circuit breaker, which opens when half of the last ten calls, at least five, got no answer, and after 30 s lets a single one through: its answer closes it, and no answer opens it again.
  - The circuit breaker is created at startup in the registry whose metrics feed the dashboard (ADR-26). A declined card is an answer and never opens it. There are no retries (ADR-29).
- **The outcome**, in a new transaction with the payment locked:
  - approved: the payment becomes `SUCCEEDED` with the reference of the provider, and `PaymentCompleted` is published;
  - declined, unanswered, refused by the bulkhead, or with the circuit breaker open: it becomes `FAILED` with `CARD_DECLINED`, `UNKNOWN_CARD` or `PROVIDER_UNAVAILABLE`. `PaymentFailed` is published internally for the saga, and on `payment.failed` through the outbox for the email to the customer (ADR-07).
- **Switch:** `rentporto.payment.charge-reservations` (true, in the Config Server) turns charging off; the reservations then wait for their payment and expire. The shared test context turns it off, so the tests of the reservation module drive the saga themselves; the tests of the charge run in a context of their own with it on.
- **Size of the card:** the `paymentMethodId` of a reservation has at most 100 characters, the size of its column.

## Alternatives considered

- **Charge inside the request that books** — the booking would wait for the provider, up to the timeout, and a slow provider would take the threads of the API.
- **Hold a database lock on the payment while calling the provider** — one connection per call in flight, and a slow provider would empty the pool.
- **Resilience4j's own bulkhead and time limiter** — the module is not in the dependencies; a bounded thread pool and `Future.get` with a timeout do the same in a few lines.
- **Mock the charge in every test** — the reservation tests would depend on the timing of an asynchronous charge they do not test.

## Consequences

### Positive

- Search, quotes and bookings keep answering while the provider is slow or the circuit breaker is open. `ProviderFailureTest` proves it end to end (RP-53): reservations paid with `card_slow` fail and open the circuit breaker, as its metric shows, and search and quotes answer both while the charges wait for the provider and while it is open.
- A reservation is charged at most once, whatever the deliveries of its request.

### Negative

- If the service stops between the call and the record of the outcome, the payment stays `PENDING`, the request is not charged again, and the reservation expires after 15 minutes. With the simulated provider nothing was actually charged; a real provider would need an idempotency key per payment.
- A call abandoned at the timeout still holds its thread until the provider answers or the interruption reaches it.
