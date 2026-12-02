-- A one-way rental occupies its pick-up station until both its return and a later capacity of that station have
-- arrived (Proposal §9.5, ADR-33).

ALTER TABLE reservations
    ADD COLUMN vehicle_returned_at    TIMESTAMPTZ,
    ADD COLUMN open_occupation_closed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX ix_reservations_open_occupations ON reservations (pickup_station, category_code)
    WHERE vehicle_returned_at IS NOT NULL AND NOT open_occupation_closed;
