-- Curated pies: public pies Project Charity provides, one per common cause, on the Pies page's Curated tab.
-- They have no owner (shown as "by Project Charity"). The list itself is in R__curated_pies.sql.
ALTER TABLE pies ALTER COLUMN user_id DROP NOT NULL;

ALTER TABLE pies
    -- A fixed id for each curated pie, so editing the list keeps the pie (its links and copy count)
    ADD COLUMN curated_key VARCHAR(40) UNIQUE,
    -- The cause a curated pie is for: a CharityCategory name
    ADD COLUMN category    VARCHAR(20),
    -- One line about a curated pie, shown on its card
    ADD COLUMN description VARCHAR(160),
    -- Every pie is either a user's or a curated one
    ADD CONSTRAINT pies_owner_or_curated CHECK (user_id IS NOT NULL OR curated_key IS NOT NULL);
