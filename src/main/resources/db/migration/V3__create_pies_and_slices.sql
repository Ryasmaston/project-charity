CREATE TABLE pies (
                      id         bigserial PRIMARY KEY,
                      user_id    BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                      name       varchar(50) NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                      UNIQUE (user_id, name)
);

CREATE TABLE pie_slices (
                            id         bigserial PRIMARY KEY,
                            pie_id     BIGINT NOT NULL REFERENCES pies(id) ON DELETE CASCADE,
                            charity_id BIGINT NOT NULL REFERENCES charities(id) ON DELETE CASCADE,
                            percentage INT    NOT NULL CHECK (percentage BETWEEN 1 AND 100),
                            UNIQUE (pie_id, charity_id)
);