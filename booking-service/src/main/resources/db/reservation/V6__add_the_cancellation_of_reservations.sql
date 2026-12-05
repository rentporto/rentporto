-- Payment of a confirmed reservation, to refund it, and the cancellation of reservations (RP-32).
ALTER TABLE reservations ADD COLUMN payment_id UUID;
ALTER TABLE reservations ADD COLUMN cancelled_at TIMESTAMPTZ;
ALTER TABLE reservations ADD COLUMN cancellation_reason VARCHAR(500);
ALTER TABLE reservations ADD COLUMN cancellation_fee_cents BIGINT;
ALTER TABLE reservations ADD COLUMN refund_cents BIGINT;
