-- Charities a user has saved, to find them again: listed on the home page and profile,
-- and the charities offered in the pie editor
CREATE TABLE saved_charities (
  id bigserial PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  charity_id BIGINT NOT NULL REFERENCES charities(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, charity_id)
);
