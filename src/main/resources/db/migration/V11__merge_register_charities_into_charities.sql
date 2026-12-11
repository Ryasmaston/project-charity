-- One charities table for every registered charity: the register extract now upserts into charities
-- (by charity_number) instead of filling register_charities. auth0_id stays null until the charity
-- links an account; points are kept across imports.
ALTER TABLE charities ADD COLUMN latest_income BIGINT;

-- Registered charity names aren't unique
ALTER TABLE charities DROP CONSTRAINT charities_name_key;

UPDATE charities SET points = 0 WHERE points IS NULL;
ALTER TABLE charities ALTER COLUMN points SET DEFAULT 0;

-- Charities that already signed up keep their id, auth0_id, name and points
INSERT INTO charities (charity_number, name, latest_income, points)
SELECT registered_number, name, latest_income, 0 FROM register_charities
ON CONFLICT (charity_number) DO UPDATE SET latest_income = EXCLUDED.latest_income;

DROP TABLE register_charities;
