-- Expiry of the reservations not paid in time, and the refund of a payment that arrives after it (RP-31).
ALTER TABLE reservations ADD COLUMN late_refund_requested_at TIMESTAMPTZ;

CREATE INDEX reservations_pending_payment_idx ON reservations (payment_deadline)
    WHERE status = 'PENDING_PAYMENT';
