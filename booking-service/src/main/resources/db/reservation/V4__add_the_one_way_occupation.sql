-- One-way rule (ADR-35): a reservation returned at another station takes up its pick-up station from the day of the
-- pick-up until its vehicle is returned and the Fleet has published the new capacity of that station.
ALTER TABLE reservations
    ADD COLUMN returned_at            TIMESTAMPTZ,
    ADD COLUMN occupation_released_at TIMESTAMPTZ;

CREATE INDEX reservations_open_occupation_idx ON reservations (pickup_station, category_code, first_day)
    WHERE pickup_station <> return_station AND occupation_released_at IS NULL;
