-- Spec 04 (market indices): facts the index rules need that can't be cheaply worked out at query time.
-- Filled by MarketExtractImporter; the defaults only cover rows written before this migration.
ALTER TABLE charity_market_data
  -- number of "What" categories (codes 101-117): 1-3 means "focused"
  ADD COLUMN what_count SMALLINT NOT NULL DEFAULT 0,
  -- number of local authorities in the charity's areas of operation
  ADD COLUMN local_authority_count SMALLINT NOT NULL DEFAULT 0,
  -- has at least one area and every area is a local authority (no regions, no countries)
  ADD COLUMN local_only BOOLEAN NOT NULL DEFAULT false,
  -- has How code 302 ("Makes grants to organisations") and its name says Trust or Foundation
  ADD COLUMN grant_making_trust BOOLEAN NOT NULL DEFAULT false,
  -- trust checks: every annual return due in the last 3 years arrived by its due date (none due = false)
  ADD COLUMN files_on_time BOOLEAN NOT NULL DEFAULT false,
  -- trust checks: has both a safeguarding and a complaints policy
  ADD COLUMN has_key_policies BOOLEAN NOT NULL DEFAULT false,
  -- trust checks: registered with HMRC for Gift Aid (unknown = false)
  ADD COLUMN gift_aid BOOLEAN NOT NULL DEFAULT false;
