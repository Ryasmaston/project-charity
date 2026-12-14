-- Spec 13: charity logos from their websites.

-- The charity's website from the register extract (charity_contact_web), as a full https:// address.
-- Filled by the nightly market import (MarketExtractImporter).
ALTER TABLE charity_market_data ADD COLUMN website VARCHAR(500);

-- One row per charity whose logo has been looked for (CharityLogoService), found or not, so lookups aren't
-- repeated until they're due again. image and content_type are set only when status is FOUND.
CREATE TABLE charity_logos (
    registered_number BIGINT PRIMARY KEY,
    image             BYTEA,
    content_type      VARCHAR(50),
    status            VARCHAR(10) NOT NULL CHECK (status IN ('FOUND', 'NONE', 'FAILED')),
    fetched_at        TIMESTAMPTZ NOT NULL
);
