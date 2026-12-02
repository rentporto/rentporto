CREATE TABLE quotes (
    id                         UUID         NOT NULL PRIMARY KEY,
    idempotency_key            VARCHAR(255) UNIQUE,
    issued_at                  TIMESTAMPTZ  NOT NULL,
    expires_at                 TIMESTAMPTZ  NOT NULL,
    category_code              VARCHAR(4)   NOT NULL,
    pickup_station             VARCHAR(3)   NOT NULL,
    return_station             VARCHAR(3)   NOT NULL,
    pickup_at                  TIMESTAMPTZ  NOT NULL,
    return_at                  TIMESTAMPTZ  NOT NULL,
    rental_days                INTEGER      NOT NULL,
    driver_age_band            VARCHAR(10)  NOT NULL,
    vat_cents                  BIGINT       NOT NULL,
    total_cents                BIGINT       NOT NULL,
    daily_rate_cents           BIGINT       NOT NULL,
    coverage                   VARCHAR(10)  NOT NULL,
    excess_cents               BIGINT       NOT NULL,
    deposit_cents              BIGINT       NOT NULL,
    fuel_price_per_litre_cents BIGINT       NOT NULL,
    refuelling_fee_cents       BIGINT       NOT NULL
);

CREATE TABLE quote_lines (
    quote_id     UUID         NOT NULL REFERENCES quotes (id),
    line_order   INTEGER      NOT NULL,
    type         VARCHAR(20)  NOT NULL,
    description  VARCHAR(255) NOT NULL,
    amount_cents BIGINT       NOT NULL,
    PRIMARY KEY (quote_id, line_order)
);

CREATE TABLE quote_extras (
    quote_id            UUID        NOT NULL REFERENCES quotes (id),
    extra_order         INTEGER     NOT NULL,
    code                VARCHAR(50) NOT NULL,
    price_per_day_cents BIGINT      NOT NULL,
    cap_cents           BIGINT      NOT NULL,
    PRIMARY KEY (quote_id, extra_order)
);
