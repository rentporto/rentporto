-- Pick-up of a reservation, from RentalStarted, and the no-show of one never picked up (RP-33).
ALTER TABLE reservations ADD COLUMN picked_up_at TIMESTAMPTZ;
ALTER TABLE reservations ADD COLUMN retained_cents BIGINT;

CREATE INDEX reservations_confirmed_pickup_idx ON reservations (pickup_at)
    WHERE status = 'CONFIRMED';
