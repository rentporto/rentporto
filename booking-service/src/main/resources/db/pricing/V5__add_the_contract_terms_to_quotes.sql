-- The contract terms of a quote (ADR-09): the base daily rate, the extras chosen and the fuel charges, frozen when the
-- quote is issued. Quotes issued before have none and expired 15 minutes after they were issued, so they get zeros.
ALTER TABLE quotes
    ADD COLUMN daily_rate_cents           BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN fuel_price_per_litre_cents BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN refuelling_fee_cents       BIGINT NOT NULL DEFAULT 0;

ALTER TABLE quotes
    ALTER COLUMN daily_rate_cents DROP DEFAULT,
    ALTER COLUMN fuel_price_per_litre_cents DROP DEFAULT,
    ALTER COLUMN refuelling_fee_cents DROP DEFAULT;

CREATE TABLE quote_extras (
    quote_id            UUID        NOT NULL REFERENCES quotes (id),
    position            INT         NOT NULL,
    code                VARCHAR(50) NOT NULL,
    price_per_day_cents BIGINT      NOT NULL,
    cap_cents           BIGINT      NOT NULL,
    quantity            INT         NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (quote_id, position)
);
