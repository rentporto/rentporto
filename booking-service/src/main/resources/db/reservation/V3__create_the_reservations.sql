-- Reservations, whose state is the state of the booking saga (ADR-06). The contract terms stay in the immutable quote
-- of the pricing module, referenced by its id (ADR-32, ADR-34). A quote is booked once, and an idempotency key creates
-- one reservation per customer.
CREATE TABLE reservations (
    id               UUID         PRIMARY KEY,
    customer_id      UUID         NOT NULL,
    idempotency_key  VARCHAR(255) NOT NULL,
    quote_id         UUID         NOT NULL,
    category_code    VARCHAR(4)   NOT NULL,
    pickup_station   VARCHAR(3)   NOT NULL,
    return_station   VARCHAR(3)   NOT NULL,
    pickup_at        TIMESTAMPTZ  NOT NULL,
    return_at        TIMESTAMPTZ  NOT NULL CHECK (return_at > pickup_at),
    first_day        DATE         NOT NULL,
    last_day         DATE         NOT NULL CHECK (last_day >= first_day),
    total_cents      BIGINT       NOT NULL CHECK (total_cents >= 0),
    status           VARCHAR(20)  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    payment_deadline TIMESTAMPTZ  NOT NULL,
    CONSTRAINT reservations_quote_id_key UNIQUE (quote_id),
    CONSTRAINT reservations_idempotency_key_key UNIQUE (customer_id, idempotency_key)
);

CREATE INDEX reservations_customer_idx ON reservations (customer_id, created_at);
