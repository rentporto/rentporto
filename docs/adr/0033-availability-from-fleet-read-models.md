# ADR-33: Availability from read models of the Fleet

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-02, ADR-07, ADR-10, ADR-15; backlog RP-26

## Context

Customers search the availability of the categories for a pick-up station and a period before they ask for a quote. ADR-10 defines availability as a count per station, category and day: the capacity minus the vehicles already reserved. The capacities and the categories belong to the `fleet-service`, which publishes `StationCapacityChanged` and `VehicleCategoryChanged`. Calling the `fleet-service` on every search would tie the availability, and later the reservation, to its uptime and latency, and its model (vehicles, plates, maintenance) is not the one the reservations need.

## Decision

- The `reservation` module keeps two read models in its schema: `CategoryView` (code, name, minimum driver age and licence years) and `CapacityView` (station, category, capacity). Only the Fleet changes them.
- An anti-corruption layer, one listener per event on the `booking.reservation.*` queues, translates the events of the Fleet into the read models through the `FleetViews` service. Each event is applied once, by the idempotent consumer (ADR-07).
- Each view records the instant of the last change applied (`occurredAt` of the envelope); an event older than it arrived out of order and is ignored. A capacity replaces the previous one.
- The vehicles reserved are kept per station, category and day in `capacity_usage`, which the reservations will write (RP-28) and lock (ADR-18).
- `GET /availability` is public and answers from these tables alone. For each category the Fleet published it returns the lowest of `capacity − reserved` across the days of the period, never below zero; a category with no capacity at the station, or with no vehicle free on one of the days, is listed with `available: 0`.
- The days of a period are every calendar day in Lisbon from the day of the pick-up to the day of the return, both included, so a vehicle is never counted free on a day it is still out. The capacity is taken at the pick-up station; the effect of a one-way rental on the return station comes with RP-29.

## Alternatives considered

- **Ask the `fleet-service` on every search** — couples the availability to another service and adds a remote call to the most frequent request.
- **Count the reservations on each search** — needs a range query over every active reservation, and is harder to lock when a reservation takes up the capacity.
- **Leave out the unavailable categories** — the customer could not tell a full category from one that does not exist.

## Consequences

### Positive

- The availability needs no other service and reads a few rows per station.
- Duplicated or out-of-order events of the Fleet do not corrupt the views.

### Negative

- The views lag behind the Fleet for as long as its events take to arrive (ADR-10 accepts this).
- A rental that returns early in the morning still takes up the whole day of the return.
