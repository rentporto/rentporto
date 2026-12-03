-- Read models of the Fleet, fed by its events through the anti-corruption layer of the reservation module.
CREATE TABLE category_views (
    code                  VARCHAR(4)   PRIMARY KEY,
    name                  VARCHAR(100) NOT NULL,
    minimum_age           INT          NOT NULL CHECK (minimum_age >= 0),
    minimum_license_years INT          NOT NULL CHECK (minimum_license_years >= 0),
    changed_at            TIMESTAMPTZ  NOT NULL
);

CREATE TABLE capacity_views (
    station_code  VARCHAR(3)  NOT NULL,
    category_code VARCHAR(4)  NOT NULL,
    capacity      INT         NOT NULL CHECK (capacity >= 0),
    changed_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (station_code, category_code)
);

-- Vehicles of a category already reserved at a station on each day; written by the reservations.
CREATE TABLE capacity_usage (
    station_code  VARCHAR(3) NOT NULL,
    category_code VARCHAR(4) NOT NULL,
    day           DATE       NOT NULL,
    reserved      INT        NOT NULL CHECK (reserved >= 0),
    PRIMARY KEY (station_code, category_code, day)
);
