# ADR-40: Viewing reservations, and the reservation of another customer

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-21, ADR-38, ADR-39; backlog RP-34

## Context

A customer follows the state of their reservations, and an agent prepares the pick-ups of the day at a station. Until now, the reservation of another customer answered `404`, as if it did not exist; RP-34 asks for `403`. The shared error handling only mapped business errors to 404, 409, 422 and 503, and the 403 of Spring Security says that the roles do not allow the operation, which is not the case here.

## Decision

- **`GET /reservations/me`** (CUSTOMER): the reservations of the authenticated customer, in every state, the most recent first.
- **`GET /reservations?station=&date=`** (AGENT): the `CONFIRMED` reservations whose pick-up time falls on that day in Lisbon at that station, the earliest first. A reservation picked up (`FULFILLED`, ADR-39), cancelled or not paid is not expected at the desk. A partial index on the station and the pick-up time of the confirmed reservations serves it.
- **Another customer:** reading or cancelling the reservation of another customer answers `403 RESERVATION_NOT_OWNED`, after the reservation is found; a reservation that does not exist answers `404 RESERVATION_NOT_FOUND`. An agent reads and cancels any reservation. This replaces the `404` of ADR-38.
- **Shared error handling:** `BusinessException.Category` gains `FORBIDDEN`, answered as `403` with the code of the exception, for a resource that exists but belongs to someone else (ADR-21).

## Alternatives considered

- **Keep `404` for the reservation of another customer** — hides that the identifier exists, but the backlog asks for `403`; identifiers are random UUIDs, so guessing one is not a practical way to learn about other reservations.
- **Throw Spring's `AccessDeniedException`** — answered with code `FORBIDDEN` and a message about roles, which a customer with the right role would not understand.
- **List all the reservations of the day, picked up or not** — the agent asked for the pick-ups still to come.

## Consequences

### Positive

- A customer sees why they cannot read a reservation, and an agent sees only what is still to come at the desk.

### Negative

- `403` tells a customer that a reservation identifier exists.
- `GET /reservations/me` returns every reservation of the customer, with no pages.
