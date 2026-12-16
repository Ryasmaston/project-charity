-- Gift Aid: when the user declared they're a UK taxpayer. NULL means they haven't (or withdrew it).
ALTER TABLE users ADD COLUMN gift_aid_declared_at TIMESTAMPTZ;
-- Whether a donation can have Gift Aid claimed on it: set when it's made (declared and not anonymous) and never changed.
ALTER TABLE transactions ADD COLUMN gift_aid BOOLEAN NOT NULL DEFAULT FALSE;
