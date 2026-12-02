# ADR-34: Reservation created in one transaction that locks the days of the capacity in ascending order, after the quote and the driver are checked

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §9.2, §9.5; ADR-06, ADR-15, ADR-22, ADR-29, ADR-31, ADR-33; backlog RP-27, RP-28, RP-35

## Context

The reservation saga starts with `POST /reservations` (ADR-06). With 2 to 3 replicas of the `booking-service`, two customers can book the last vehicle of a category at the same instant, and the proposal asks that they are never both accepted. Before booking, the quote must be valid and not used, and the driver must be eligible, which needs a call to the customer-service (ADR-22) that can take up to 2 s.

## Decision

- The quote is read through `PricingApi` (ADR-15): it must exist and not have expired. The driver profile is read from the customer-service and the `EligibilityPolicy` is applied. Both happen before the transaction, so no lock waits for the customer-service.
- Then, in one transaction:
  1. the quote must not have been booked (`QUOTE_ALREADY_USED`); a unique constraint on the `quote_id` also guards it between replicas;
  2. the days of the `CapacityView` that the reservation occupies (ADR-33) are locked with `SELECT … FOR UPDATE`, always in ascending order of day, so two transactions never wait for each other in a cycle;
  3. each day must have a vehicle available (`NO_AVAILABILITY`), and each counts the reservation;
  4. the reservation is created in `PENDING_PAYMENT`, with a payment deadline of 15 minutes;
  5. the internal event `ReservationPaymentRequested` is recorded in the event publication registry, which is the outbox between the modules (ADR-31); the `payment` module charges the test card after the commit (ADR-29).
- The response is `202 Accepted` with a `Location` header to follow the reservation.
- An `Idempotency-Key` creates one reservation per customer (unique constraint); a repeated request gets the same reservation, even after its quote has expired.
- A pick-up more than 90 days away is refused (`BEYOND_BOOKING_HORIZON`).

## Alternatives considered

- **Optimistic locking with retries** — under contention for the last vehicle most requests would retry, and the answer would depend on timing.
- **An advisory lock per station and category** — would serialise every booking of the category at the station, even on other days.
- **Check the driver inside the transaction** — the locks would be held for up to 2 s of a remote call.
- **`ChargePayment` sent through RabbitMQ** — the payment is a module of the same service (ADR-15), so an internal event in the registry is enough and needs no queue.

## Consequences

### Positive

- The last vehicle is never promised twice: a test books it with ten customers at the same time, 20 times in a row (RP-35).
- Bookings of different stations, categories or days do not wait for each other.
- A slow customer-service does not hold locks, and its circuit breaker answers `503` at once while it is open.

### Negative

- A booking locks one row per day it occupies; a one-way rental locks every day up to the end of the horizon.
- The availability shown is a moment in time: a reservation can still be refused with `NO_AVAILABILITY` right after.
