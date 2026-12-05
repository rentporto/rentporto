-- Pick-ups of the day at a station, for the agents (RP-34).
CREATE INDEX reservations_station_pickup_idx ON reservations (pickup_station, pickup_at)
    WHERE status = 'CONFIRMED';
