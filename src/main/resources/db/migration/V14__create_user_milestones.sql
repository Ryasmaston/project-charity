-- Things a user has done at least once, for the giver tiers (docs/specs/giver-tiers.md): the Getting started steps
-- for Bronze, and a schedule for Silver and up. Saved charities, pies, schedules and cause choices are deleted
-- outright, so this is the only record that they ever existed. Donations aren't here: they're never deleted.
-- milestone is a Milestone enum name. The primary key keeps only the first time each one is reached.
CREATE TABLE user_milestones (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    milestone  VARCHAR(40) NOT NULL,
    reached_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, milestone)
);

-- Backfill from what users have today. Anything they've already deleted can't be recovered.
INSERT INTO user_milestones (user_id, milestone, reached_at)
SELECT user_id, 'CHOSE_CAUSES', now() FROM user_category_preferences GROUP BY user_id;

INSERT INTO user_milestones (user_id, milestone, reached_at)
SELECT user_id, 'SAVED_CHARITY', MIN(created_at) FROM saved_charities GROUP BY user_id;

INSERT INTO user_milestones (user_id, milestone, reached_at)
SELECT user_id, 'MADE_PIE', MIN(created_at) FROM pies GROUP BY user_id;

INSERT INTO user_milestones (user_id, milestone, reached_at)
SELECT user_id, 'SET_UP_SCHEDULE', MIN(created_at) FROM scheduled_donations GROUP BY user_id;
