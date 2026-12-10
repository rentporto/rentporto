-- Refunds of the prepayments (RP-39, ADR-43). A refund is a payment of type REFUND that names the prepayment it gives
-- back; a prepayment is refunded at most once, so a refund request delivered twice refunds once.
ALTER TABLE payments ADD COLUMN refund_of UUID REFERENCES payments (id);
ALTER TABLE payments ADD COLUMN refund_reason VARCHAR(40);

CREATE UNIQUE INDEX payments_one_refund_idx ON payments (refund_of) WHERE type = 'REFUND';
