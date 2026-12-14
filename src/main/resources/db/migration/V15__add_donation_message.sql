-- Donation messages (spec 10): an optional note a user adds to a donation. Pie and scheduled donations have none.
ALTER TABLE transactions ADD COLUMN message VARCHAR(255);
