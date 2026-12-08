-- Payments of the reservations through the simulated provider (ADR-29, ADR-42). A reservation has at most one
-- prepayment, so a charge request delivered twice charges it once.
CREATE TABLE payments (
    id                 UUID         PRIMARY KEY,
    reservation_id     UUID         NOT NULL,
    customer_id        UUID         NOT NULL,
    type               VARCHAR(20)  NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    amount_cents       BIGINT       NOT NULL CHECK (amount_cents > 0),
    payment_method_id  VARCHAR(100) NOT NULL,
    provider_reference VARCHAR(100),
    failure_reason     VARCHAR(40),
    created_at         TIMESTAMPTZ  NOT NULL,
    completed_at       TIMESTAMPTZ
);

CREATE UNIQUE INDEX payments_one_prepayment_idx ON payments (reservation_id) WHERE type = 'PREPAYMENT';
