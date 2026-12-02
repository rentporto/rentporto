CREATE TABLE categories (
    code VARCHAR(4)   NOT NULL PRIMARY KEY,
    name VARCHAR(100) NOT NULL
);

CREATE TABLE rate_cards (
    category_code    VARCHAR(4) NOT NULL PRIMARY KEY REFERENCES categories (code),
    daily_rate_cents BIGINT     NOT NULL CHECK (daily_rate_cents >= 0)
);

CREATE TABLE seasons (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(100)  NOT NULL,
    first_day  DATE          NOT NULL,
    last_day   DATE          NOT NULL,
    multiplier NUMERIC(6, 3) NOT NULL CHECK (multiplier > 0),
    CHECK (last_day >= first_day)
);

CREATE TABLE fees (
    code         VARCHAR(20) NOT NULL PRIMARY KEY,
    amount_cents BIGINT      NOT NULL CHECK (amount_cents >= 0),
    per          VARCHAR(10) NOT NULL
);

CREATE TABLE extras (
    code                VARCHAR(50)  NOT NULL PRIMARY KEY,
    name                VARCHAR(100) NOT NULL,
    price_per_day_cents BIGINT       NOT NULL CHECK (price_per_day_cents >= 0),
    cap_cents           BIGINT       NOT NULL CHECK (cap_cents >= 0)
);

CREATE TABLE coverages (
    code                VARCHAR(10) NOT NULL PRIMARY KEY,
    price_per_day_cents BIGINT      NOT NULL CHECK (price_per_day_cents >= 0),
    excess_cents        BIGINT      NOT NULL CHECK (excess_cents >= 0),
    deposit_cents       BIGINT      NOT NULL CHECK (deposit_cents >= 0)
);

-- A starting price list, which the pricing manager changes through the API. Rates are set per category, once the
-- Fleet publishes it.
INSERT INTO fees (code, amount_cents, per) VALUES
    ('AIRPORT', 2500, 'RENTAL'),
    ('ONE_WAY', 5000, 'RENTAL'),
    ('YOUNG_DRIVER', 1000, 'DAY');

INSERT INTO extras (code, name, price_per_day_cents, cap_cents) VALUES
    ('CHILD_SEAT', 'Child seat', 600, 6000),
    ('GPS', 'GPS', 800, 6000),
    ('ADDITIONAL_DRIVER', 'Additional driver', 700, 7000);

INSERT INTO coverages (code, price_per_day_cents, excess_cents, deposit_cents) VALUES
    ('BASIC', 0, 150000, 100000),
    ('MEDIUM', 900, 75000, 50000),
    ('FULL', 1800, 0, 30000);
