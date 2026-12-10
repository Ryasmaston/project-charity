-- What a user is interested in, one row per choice:
--   WHAT  = Charity Commission "What" classification code (e.g. 111 = Animals)
--   WHO   = Charity Commission "Who" classification code (e.g. 201 = Children / young people)
--   WHERE = area of operation name as the Commission writes it (e.g. 'Throughout London', 'Leeds City')
CREATE TABLE user_category_preferences (
  id bigserial PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  preference_type varchar(10) NOT NULL CHECK (preference_type IN ('WHAT', 'WHO', 'WHERE')),
  value varchar(100) NOT NULL,
  UNIQUE (user_id, preference_type, value)
);
