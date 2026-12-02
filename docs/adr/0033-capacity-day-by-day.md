# ADR-33: Capacity kept day by day up to the booking horizon, and one-way rentals that hold their pick-up station until the Fleet counts their return

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §6, §9.5; ADR-06, ADR-10; backlog RP-26, RP-28, RP-29

## Context

Reservations are made by category (ADR-10). The Fleet publishes in `StationCapacityChanged` how many vehicles of a category a station can deliver now: one number, without a day and without an instant of its own. The availability is the capacity minus the active reservations that occupy the station on each day (Proposal §6), and two requests for the last vehicle must never both be accepted (Proposal §9.5). A one-way rental takes its vehicle to another station, and the Fleet only counts it there after the return.

## Decision

- The `CapacityView` has one row per station, category and day, with the capacity published by the Fleet and the number of reservations that occupy the station that day. The availability is the difference, never negative.
- When a capacity arrives, the days from today to the end of the booking horizon (90 days) are kept, and every day kept from today on takes the new capacity. The order of the capacities is the instant of their event (`occurredAt`): an older capacity that arrives late changes nothing.
- A day beyond those kept has the capacity published last and no reservations; a category whose capacity was never published has none. A new day is inserted with `ON CONFLICT DO NOTHING`, so two replicas can keep it at the same time.
- The `CategoryView` keeps the name of each category and the minimum age and years of licence of its drivers, for the availability and the eligibility.
- The days are those of the stations' time zone (Europe/Lisbon). A round trip occupies each day from the pick-up to the return. A one-way rental occupies its pick-up station from the pick-up day to the end of the horizon, because its vehicle does not come back.
- A one-way rental stops occupying its pick-up station once both its `VehicleReturned` and a capacity of that station published after the return have arrived, in any order. A station may show one vehicle too few for a moment, never one too many.
- The availability of a period is the lowest across the days it would occupy.

## Alternatives considered

- **One capacity per station and category, without days** — every booking would count the reservations of all its days on each request, and there would be no row per day to lock.
- **Release a one-way rental at its return date** — the vehicle is no longer at the pick-up station, so the station would be overbooked until the Fleet moves it back.
- **Release a one-way rental as soon as `VehicleReturned` arrives** — if it arrives before the new capacity, the pick-up station shows one vehicle too many.
- **Keep the days without a horizon** — rows for every day of every future year, most of them never booked.

## Consequences

### Positive

- The availability of a period is read from at most one row per day.
- The rows of a period are what a booking locks (RP-28), so bookings of different stations, categories or days do not wait for each other.
- Late and repeated capacities do not undo newer ones.

### Negative

- Each station and category has about 90 rows; with 4 stations and their categories, a few thousand rows.
- A one-way rental not returned after the horizon stops counting on the days that enter the horizon later.
