-- Settlement of the deposits (RP-41, ADR-45). A deposit is settled by a CAPTURE of what is due, up to the deposit,
-- which releases the rest, and by an EXTRA_CHARGE of what is due above it, on the same card; each names the deposit
-- it settles, and a deposit has at most one of each, so a settlement requested twice charges once. A capture may be
-- zero, when the agreement is discarded: it releases the whole deposit.
ALTER TABLE payments ADD COLUMN settles UUID REFERENCES payments (id);
ALTER TABLE payments ADD COLUMN released_cents BIGINT;
ALTER TABLE payments ADD COLUMN settled_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE payments DROP CONSTRAINT payments_amount_cents_check;
ALTER TABLE payments ADD CONSTRAINT payments_amount_cents_check
    CHECK (amount_cents > 0 OR (type = 'CAPTURE' AND amount_cents = 0));

CREATE UNIQUE INDEX payments_one_capture_idx ON payments (settles) WHERE type = 'CAPTURE';
CREATE UNIQUE INDEX payments_one_extra_charge_idx ON payments (settles) WHERE type = 'EXTRA_CHARGE';
