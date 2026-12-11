-- Social media on the charity page (spec 09). All optional: with no facebook_url the page looks for a
-- Facebook link on the charity's website; show_facebook lets a charity hide Facebook either way.
ALTER TABLE charities ADD COLUMN facebook_url VARCHAR(255);
ALTER TABLE charities ADD COLUMN show_facebook BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE charities ADD COLUMN curator_feed_id VARCHAR(64);
