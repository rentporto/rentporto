# ADR-39: Pick-up and no-show of a reservation

- **Status:** Accepted
- **Date:** 2026-12-05
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** Proposal §1.5; ADR-06, ADR-07, ADR-18, ADR-29, ADR-35, ADR-36, ADR-37, ADR-38; backlog RP-33, RP-34, RP-39

## Context

The proposal says that a reservation not picked up 2 hours after its pick-up time becomes a no-show, and that one day is kept, as in a late cancellation. Only the rental-service knows that a vehicle was picked up, and tells it with `RentalStarted`. Without that event, the reservation module would take every confirmed reservation for a no-show and refund it, even one already on the road.

## Decision

- **Pick-up:** the reservation module consumes `RentalStarted` on `booking.reservation.rental-started`, once per event (ADR-07). A `CONFIRMED` reservation becomes `FULFILLED` and keeps the instant of the pick-up; its capacity stays taken, now by its rental. This is acceptance criterion 3 of RP-34, done here because the no-show depends on it.
- **No-show:** `ReservationNoShowScheduler` runs every `rentporto.reservation.no-show.poll-interval` (1 minute by default, in the Config Server), on one replica at a time through the shared lock `reservation-no-shows` (ADR-18). Each run takes up to 100 `CONFIRMED` reservations whose pick-up time was 2 hours ago or more, the oldest first, each in its own transaction, locked like its pick-up and its cancellation:
  - it becomes `NO_SHOW` keeping the price of one day, as computed for a late cancellation, and never more than the total (ADR-38);
  - its capacity is released, including the open occupation of a one-way reservation (ADR-35);
  - when the rest is above zero, the internal event `RefundPayment` (reason `NO_SHOW`) asks the payment module to refund it (RP-39);
  - `ReservationNoShow` with the amount kept is written to the outbox.
- **Order of the two:** whichever arrives second sees the state the first left. A `RentalStarted` for a reservation already `NO_SHOW` changes nothing and is logged; a `FULFILLED` reservation is never a no-show and can no longer be cancelled.

## Alternatives considered

- **Ask the rental-service whether the vehicle was picked up when the scheduler runs** — a synchronous call per reservation, and the no-show would stop when the rental-service is down.
- **Leave the pick-up to RP-34 and mark no-shows meanwhile** — every confirmed reservation would become a no-show and be refunded, even once picked up.
- **One scheduler for the expiry and the no-shows** — the two run at different intervals and fail independently.

## Consequences

### Positive

- A vehicle not picked up is free for others at most one poll interval after the 2 hours.
- The customer gets back everything but one day, without anyone at the desk.

### Negative

- A pick-up whose `RentalStarted` reaches the booking-service more than 2 hours after the pick-up time, for instance while the broker is down, finds the reservation already `NO_SHOW`; the desk must then sort it out.
