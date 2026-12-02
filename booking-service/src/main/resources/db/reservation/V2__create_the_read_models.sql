-- Read models of the Fleet, fed by the Anti-Corruption Layer (Proposal §9.5, ADR-10).
-- A capacity_views row is the capacity of a category at a station on a day, and the reservations that occupy it;
-- it is also the row a reservation locks (ADR-33).

CREATE TABLE category_views (
    category_code         TEXT PRIMARY KEY,
    name                  TEXT NOT NULL,
    minimum_age           INT  NOT NULL,
    minimum_license_years INT  NOT NULL
);

CREATE TABLE capacity_views (
    station_code        TEXT        NOT NULL,
    category_code       TEXT        NOT NULL,
    day                 DATE        NOT NULL,
    capacity            INT         NOT NULL CHECK (capacity >= 0),
    reserved            INT         NOT NULL CHECK (reserved >= 0),
    capacity_changed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (station_code, category_code, day)
);
