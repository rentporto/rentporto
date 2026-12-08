# ADR-34: Creating a reservation with its days locked in one transaction

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-06, ADR-07, ADR-09, ADR-10, ADR-15, ADR-29, ADR-31, ADR-32, ADR-33; backlog RP-28

## Context

Creating a reservation is the first step of the saga (ADR-06): the capacity, the quote and the payment meet. At the airport in summer, two customers can ask for the last vehicle of a category at the same time, and only one may get it. The driver profile comes from the customer-service (RP-27), which cannot be called while rows are locked. A customer who repeats the request, because the answer did not arrive, must get the same reservation, and a quote can be booked only once.

## Decision

- `POST /reservations` first reads the repeated request: the same customer and `Idempotency-Key` get the same reservation, even after the quote has expired.
- Then, outside any transaction, the quote is read through `PricingApi` and the driver is checked against the customer-service (RP-27). A pick-up more than 90 days away is refused with 422 `BEYOND_BOOKING_HORIZON`.
- In one transaction:
  - the days the reservation takes up at its pick-up station (ADR-33) get a row in `capacity_usage` if they have none (`INSERT … ON CONFLICT DO NOTHING`) and are locked in ascending order of day (`SELECT … FOR UPDATE`), so two transactions on the same days never deadlock;
  - every day must have `reserved < capacity`, or the answer is 409 `NO_AVAILABILITY` and nothing is taken up; otherwise each day takes up one more vehicle;
  - the reservation is created in `PENDING_PAYMENT`, with a payment deadline 15 minutes later;
  - the internal event `ReservationPaymentRequested` is published. The JPA event publication registry stores it in the same transaction and hands it to the payment module after the commit (ADR-31), so the registry is the outbox of the internal events (ADR-07), and no `ChargePayment` message goes to RabbitMQ.
- The uniqueness of the quote and of the key is guaranteed by the `reservation` schema: `UNIQUE (quote_id)` gives 409 `QUOTE_ALREADY_USED`, and `UNIQUE (customer_id, idempotency_key)` makes a concurrent repetition read the reservation stored first.
- The reservation stores the quote id and the total; the contract terms stay in the immutable quote (ADR-32), which the saga reads through `PricingApi` when it publishes `ReservationConfirmed` (ADR-09, RP-30).
- The response is 202 with a `Location` to `GET /reservations/{id}`, which a customer can read only for their own reservations (404 for the others) and an agent for any.
- The events the reservation module publishes to the other modules are a second named interface, `events`, in `application/model/event`, next to the `provided` interface of ADR-31. *Replaced by ADR-36: the payment events, `ReservationPaymentRequested` included, belong to the `payment` module, so the two modules do not depend on each other in a cycle.*

## Alternatives considered

- **Count the active reservations of each day on every booking** — a range query that cannot be locked without locking the whole table.
- **Optimistic locking with a version per day** — the requests for the last vehicle would fail and retry exactly when the demand is highest.
- **Mark the quote as used in the `pricing` schema** — the reservation and the quote would have to stay consistent across two schemas; the unique constraint in the `reservation` schema is enough.
- **Copy the contract terms into the reservation** — duplicates data that the quote already keeps and never changes.

## Consequences

### Positive

- Two requests for the last vehicle are never both accepted. `OverbookingTest` proves it against a real PostgreSQL (RP-35): requests released at the same instant, 20 times in a row, for the last vehicle and over overlapping periods. Without the locks, both of its tests fail; the vehicle already booked makes the days exist, so the race is decided by the locks and not by the first insert of a day.
- The payment is requested exactly when the reservation exists: both are committed together, or neither.

### Negative

- Every reservation of a station and category waits for the others that lock the same days.
- The rows of `capacity_usage` grow with the days booked; old days can be removed once their reservations end.
