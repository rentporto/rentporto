-- Security deposits held at pick-up (RP-40, ADR-44). A deposit is a payment of type DEPOSIT on the card of the
-- prepayment of the reservation, for a rental; an idempotency key gives one deposit per reservation, so a request
-- repeated with the same key gets the same deposit. attempted_at is when it was last sent to the provider.
ALTER TABLE payments ADD COLUMN rental_id UUID;
ALTER TABLE payments ADD COLUMN idempotency_key VARCHAR(255);
ALTER TABLE payments ADD COLUMN attempted_at TIMESTAMP WITH TIME ZONE;

CREATE UNIQUE INDEX payments_one_deposit_per_key_idx ON payments (reservation_id, idempotency_key)
    WHERE type = 'DEPOSIT';
