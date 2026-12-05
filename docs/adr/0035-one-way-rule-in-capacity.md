# ADR-35: One-way rule in capacity

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-07, ADR-10, ADR-33, ADR-34; backlog RP-29

## Context

The capacity the Fleet publishes for a station counts the vehicles whose station it is, also while they are rented out. A vehicle picked up at OPO and returned at MAT leaves OPO for good, but OPO's capacity still counts it until the `fleet-service` handles `VehicleReturned` and publishes the new capacities of both stations. The `VehicleReturned` of the `rental-service` and the `StationCapacityChanged` of the `fleet-service` reach the `booking-service` in any order. ADR-10 accepts that the availability errs towards one vehicle too few, never one too many.

## Decision

- **Open occupation:** a one-way reservation takes up its pick-up station from the day of the pick-up with no end.
  - When it is created, every day from the pick-up to the end of the 90-day booking horizon, or to the return if that is later, gets a row in `capacity_usage` and must have a vehicle free; the rows that already exist after those days are taken up too.
  - A day that gets its row later, because the horizon moved on, starts with the open occupations that cover it, and the availability of a day with no row counts them as well. So the open occupation also covers the days that enter the horizon after the reservation was made.
- **End of the occupation:** it stops counting only when both have arrived, in either order:
  - the `VehicleReturned` of the reservation, consumed on `booking.reservation.vehicle-returned` through an anti-corruption layer that keeps only the reservation and the instant of the return;
  - a `StationCapacityChanged` of the pick-up station changed at or after that return, which no longer counts the vehicle.
  Then every day from the pick-up day on frees one vehicle.
- **Ordering:** every change to the vehicles taken up at a station and category locks the row of its `CapacityView` first (`SELECT … FOR UPDATE`), then its days in ascending order (ADR-34). This applies to a booking, to a return and to a new capacity, so they never interleave, and a day that gets its row never misses an occupation being created.
- The return is compared with the capacity by the instants of their envelopes (ADR-07). A clock of the `rental-service` ahead of that of the `fleet-service` only delays the release until the next capacity, which errs towards one vehicle too few.

## Alternatives considered

- **Release the occupation on `VehicleReturned`** — between the return and the new capacity, OPO would show the vehicle that already left.
- **Take up only the days up to the horizon of the day of the booking** — the days that enter the horizon afterwards would show the vehicle as free at OPO.
- **Ask the `fleet-service` for the capacity at each search** — couples the availability to another service (ADR-33).

## Consequences

### Positive

- A station never shows a vehicle that is not there, whatever the order of the events.
- Round-trip reservations are unchanged: they take up only the days of their period.

### Negative

- A one-way booking locks and updates every day from its pick-up on, around 90 rows.
- Until the Fleet publishes the new capacity, the pick-up station shows one vehicle too few.
- The sagas that end a one-way reservation without a return (payment failed, expiry, cancellation) must also release its open occupation (RP-30, RP-31, RP-32).
