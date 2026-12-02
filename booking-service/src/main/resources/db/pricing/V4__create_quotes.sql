-- Quotes are immutable: every line is stored, so the reservation and the receipt never recalculate (ADR-14).
CREATE TABLE quotes (
    id              UUID        PRIMARY KEY,
    idempotency_key VARCHAR(100) UNIQUE,
    issued_at       TIMESTAMPTZ NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    category_code   VARCHAR(4)     NOT NULL,
    pickup_station  VARCHAR(3)     NOT NULL,
    return_station  VARCHAR(3)     NOT NULL,
    pickup_at       TIMESTAMPTZ NOT NULL,
    return_at       TIMESTAMPTZ NOT NULL,
    rental_days     INT         NOT NULL CHECK (rental_days > 0),
    driver_age_band VARCHAR(10) NOT NULL,
    coverage        VARCHAR(10) NOT NULL,
    vat_cents       BIGINT      NOT NULL,
    total_cents     BIGINT      NOT NULL,
    excess_cents    BIGINT      NOT NULL,
    deposit_cents   BIGINT      NOT NULL
);

CREATE TABLE quote_lines (
    quote_id     UUID         NOT NULL REFERENCES quotes (id),
    position     INT          NOT NULL,
    type         VARCHAR(20)  NOT NULL,
    description  VARCHAR(200) NOT NULL,
    amount_cents BIGINT       NOT NULL,
    PRIMARY KEY (quote_id, position)
);
