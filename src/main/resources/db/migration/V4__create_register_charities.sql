-- Registered main charities from the Charity Commission's daily register extract, for fuzzy name search.
-- Filled and refreshed by RegisterExtractImporter, not by migrations.
CREATE TABLE register_charities (
  registered_number BIGINT PRIMARY KEY,
  name TEXT NOT NULL,
  latest_income BIGINT
);
