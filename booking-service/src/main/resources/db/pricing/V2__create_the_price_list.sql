-- Categories published by the Fleet (VehicleCategoryChanged): a rate can only be set for one of them.
CREATE TABLE categories (
    code       VARCHAR(4)      PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    changed_at TIMESTAMPTZ  NOT NULL
);

CREATE TABLE rate_cards (
    category_code    VARCHAR(4)     PRIMARY KEY REFERENCES categories (code),
    daily_rate_cents BIGINT      NOT NULL CHECK (daily_rate_cents > 0),
    updated_at       TIMESTAMPTZ NOT NULL
);

CREATE TABLE seasons (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(100)  NOT NULL,
    first_day  DATE          NOT NULL,
    last_day   DATE          NOT NULL,
    multiplier NUMERIC(6, 3) NOT NULL CHECK (multiplier > 0),
    CHECK (first_day <= last_day)
);

CREATE TABLE fees (
    code         VARCHAR(20) PRIMARY KEY,
    amount_cents BIGINT      NOT NULL CHECK (amount_cents >= 0),
    basis        VARCHAR(10) NOT NULL
);

CREATE TABLE extras (
    code                VARCHAR(50)  PRIMARY KEY,
    name                VARCHAR(100) NOT NULL,
    price_per_day_cents BIGINT       NOT NULL CHECK (price_per_day_cents >= 0),
    cap_cents           BIGINT       NOT NULL CHECK (cap_cents >= price_per_day_cents)
);

CREATE TABLE coverages (
    code                VARCHAR(10) PRIMARY KEY,
    price_per_day_cents BIGINT      NOT NULL CHECK (price_per_day_cents >= 0),
    excess_cents        BIGINT      NOT NULL CHECK (excess_cents >= 0),
    deposit_cents       BIGINT      NOT NULL CHECK (deposit_cents >= 0)
);
