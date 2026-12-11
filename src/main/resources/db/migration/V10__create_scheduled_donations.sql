-- Recurring donations: a fixed number of points to one charity, or through one of the user's pies,
-- every week, every other week or every month. (V9 is taken by another feature.)
CREATE TABLE scheduled_donations (
    id            bigserial PRIMARY KEY,
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_type   varchar(10) NOT NULL CHECK (target_type IN ('CHARITY', 'PIE')),
    -- Set to null if the charity leaves or the pie is deleted; the schedule then pauses at its next payment
    charity_id    BIGINT REFERENCES charities(id) ON DELETE SET NULL,
    pie_id        BIGINT REFERENCES pies(id) ON DELETE SET NULL,
    amount        INT         NOT NULL CHECK (amount > 0),
    frequency     varchar(12) NOT NULL CHECK (frequency IN ('WEEKLY', 'FORTNIGHTLY', 'MONTHLY')),
    day_of_week   INT CHECK (day_of_week BETWEEN 1 AND 7),   -- ISO: 1 = Monday
    day_of_month  INT CHECK (day_of_month BETWEEN 1 AND 31), -- in shorter months, pays on the last day
    next_run_on   DATE        NOT NULL,                           -- a date in UK time (the first one is chosen by the user)
    status        varchar(10) NOT NULL CHECK (status IN ('ACTIVE', 'PAUSED')),
    paused_reason varchar(200),
    created_at    TIMESTAMPTZ NOT NULL,
    -- Only the target matching target_type may be set (both can be null once it's gone)
    CHECK ((target_type = 'CHARITY' AND pie_id IS NULL) OR (target_type = 'PIE' AND charity_id IS NULL)),
    -- Weekly and fortnightly pick a weekday; monthly picks a day of the month
    CHECK ((frequency = 'MONTHLY' AND day_of_month IS NOT NULL AND day_of_week IS NULL)
        OR (frequency <> 'MONTHLY' AND day_of_week IS NOT NULL AND day_of_month IS NULL))
);

CREATE INDEX idx_scheduled_donations_user ON scheduled_donations (user_id);
CREATE INDEX idx_scheduled_donations_due ON scheduled_donations (next_run_on) WHERE status = 'ACTIVE';

-- What happened on each due date. One row per schedule and due date, so a due date can never be paid twice,
-- whether by the hourly job, a restart or "Pay now".
CREATE TABLE scheduled_donation_runs (
    id            bigserial PRIMARY KEY,
    schedule_id   BIGINT      NOT NULL REFERENCES scheduled_donations(id) ON DELETE CASCADE,
    due_on        DATE        NOT NULL,
    ran_at        TIMESTAMPTZ NOT NULL,
    outcome       varchar(30) NOT NULL CHECK (outcome IN ('PAID', 'SKIPPED_NOT_ENOUGH_POINTS', 'PAUSED_TARGET_GONE', 'PAUSED_PIE_INCOMPLETE')),
    points_amount INT,        -- what was donated; null unless PAID
    UNIQUE (schedule_id, due_on)
);
