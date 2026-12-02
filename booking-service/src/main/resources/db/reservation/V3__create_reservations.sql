-- Reservations, whose state is the state of the booking saga (ADR-06), with the contract terms of the quote booked
-- (ADR-09). A quote is booked once, and an idempotency key creates one reservation per customer.

CREATE TABLE reservations (
    id                         UUID PRIMARY KEY,
    idempotency_key            TEXT        NOT NULL,
    customer_id                UUID        NOT NULL,
    quote_id                   UUID        NOT NULL,
    category_code              TEXT        NOT NULL,
    pickup_station             TEXT        NOT NULL,
    return_station             TEXT        NOT NULL,
    pickup_at                  TIMESTAMPTZ NOT NULL,
    return_at                  TIMESTAMPTZ NOT NULL CHECK (return_at > pickup_at),
    driver_age_band            TEXT        NOT NULL,
    total_cents                BIGINT      NOT NULL CHECK (total_cents >= 0),
    daily_rate_cents           BIGINT      NOT NULL,
    coverage                   TEXT        NOT NULL,
    excess_cents               BIGINT      NOT NULL,
    deposit_cents              BIGINT      NOT NULL,
    fuel_price_per_litre_cents BIGINT      NOT NULL,
    refuelling_fee_cents       BIGINT      NOT NULL,
    first_day_occupied         DATE        NOT NULL,
    last_day_occupied          DATE        NOT NULL,
    status                     TEXT        NOT NULL,
    created_at                 TIMESTAMPTZ NOT NULL,
    payment_deadline           TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_reservations_quote UNIQUE (quote_id),
    CONSTRAINT uq_reservations_idempotency_key UNIQUE (customer_id, idempotency_key)
);

CREATE INDEX ix_reservations_customer ON reservations (customer_id, created_at);

CREATE TABLE reservation_extras (
    reservation_id      UUID   NOT NULL REFERENCES reservations (id),
    extra_order         INT    NOT NULL,
    code                TEXT   NOT NULL,
    price_per_day_cents BIGINT NOT NULL,
    cap_cents           BIGINT NOT NULL,
    PRIMARY KEY (reservation_id, extra_order)
);
