-- Pies can be shared publicly; copies remember which pie they came from.
-- visibility is text rather than a boolean so an UNLISTED (link-only) option can be added later.
ALTER TABLE pies
    ADD COLUMN visibility VARCHAR(10) NOT NULL DEFAULT 'PRIVATE'
        CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    -- Deleting the original keeps its copies; they just lose the link
    ADD COLUMN copied_from_pie_id BIGINT REFERENCES pies(id) ON DELETE SET NULL,
    -- When the pie was last made public, for the "New" list (a pie may be shared long after it was made)
    ADD COLUMN shared_at TIMESTAMPTZ;

CREATE INDEX idx_pies_public ON pies (shared_at) WHERE visibility = 'PUBLIC';
CREATE INDEX idx_pies_copied_from ON pies (copied_from_pie_id);
