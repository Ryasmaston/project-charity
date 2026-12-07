CREATE TABLE users (
  id bigserial PRIMARY KEY,
  auth0_id TEXT,
  username varchar(50) NOT NULL UNIQUE,
  email varchar(100) NOT NULL UNIQUE,
  points INT
);

CREATE TABLE charities (
  id bigserial PRIMARY KEY,
  auth0_id TEXT,
  name varchar(50) NOT NULL UNIQUE,
  points INT
);

CREATE TABLE transactions (
  id bigserial PRIMARY KEY,
  user_id BIGINT REFERENCES users(id),
  charity_id BIGINT REFERENCES charities(id),
  points_amount INT,
  created_at TIMESTAMP
);
