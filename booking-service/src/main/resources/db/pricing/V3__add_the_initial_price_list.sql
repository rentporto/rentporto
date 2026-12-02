-- Initial fees, extras and coverages, which a pricing manager can replace through the API. There are no rates: each
-- needs a category published by the Fleet.
INSERT INTO fees (code, amount_cents, basis) VALUES
    ('AIRPORT', 2500, 'RENTAL'),
    ('ONE_WAY', 4000, 'RENTAL'),
    ('YOUNG_DRIVER', 1000, 'DAY');

INSERT INTO extras (code, name, price_per_day_cents, cap_cents) VALUES
    ('CHILD_SEAT', 'Child seat', 500, 2500),
    ('GPS', 'GPS navigator', 700, 3500),
    ('ADDITIONAL_DRIVER', 'Additional driver', 800, 4000);

INSERT INTO coverages (code, price_per_day_cents, excess_cents, deposit_cents) VALUES
    ('BASIC', 0, 150000, 120000),
    ('MEDIUM', 1200, 100000, 60000),
    ('FULL', 2500, 0, 20000);
