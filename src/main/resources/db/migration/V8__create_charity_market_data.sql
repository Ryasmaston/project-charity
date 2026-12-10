-- Market data for every registered main charity, from the Charity Commission's daily register extract.
-- Filled and replaced daily by MarketExtractImporter (com.example.project_charity.market), not by migrations.
CREATE TABLE charity_market_data (
  registered_number BIGINT PRIMARY KEY,
  name TEXT NOT NULL,
  date_of_registration DATE,
  latest_year_end DATE,
  latest_income BIGINT,
  latest_expenditure BIGINT,
  previous_income BIGINT,
  income_change_pct NUMERIC(8,1),
  income_band varchar(20),
  insolvent BOOLEAN,
  in_administration BOOLEAN,
  reporting_status TEXT,
  -- passes ClassicCharityPolicy (not mainly religious, not a private school, NHS body or university)
  classic BOOLEAN NOT NULL,
  -- not insolvent, not in administration, reporting status not Submission Overdue / Submission Double Default
  in_good_standing BOOLEAN NOT NULL,
  imported_at TIMESTAMPTZ NOT NULL
);

-- "What" (101-117) and "Who" (201-207) classification codes only; names come from CharityCategory / CharityBeneficiary.
CREATE TABLE charity_market_classifications (
  registered_number BIGINT NOT NULL REFERENCES charity_market_data (registered_number) ON DELETE CASCADE,
  code SMALLINT NOT NULL,
  PRIMARY KEY (registered_number, code)
);

-- Areas of operation, by name exactly as OperatingAreaCatalog (and user_category_preferences) write them.
CREATE TABLE charity_market_areas (
  registered_number BIGINT NOT NULL REFERENCES charity_market_data (registered_number) ON DELETE CASCADE,
  area_name TEXT NOT NULL,
  PRIMARY KEY (registered_number, area_name)
);

CREATE INDEX charity_market_data_latest_income_idx ON charity_market_data (latest_income);
CREATE INDEX charity_market_data_income_change_idx ON charity_market_data (income_change_pct);
CREATE INDEX charity_market_data_classic_idx ON charity_market_data (classic);
CREATE INDEX charity_market_data_in_good_standing_idx ON charity_market_data (in_good_standing);
CREATE INDEX charity_market_classifications_code_idx ON charity_market_classifications (code);
CREATE INDEX charity_market_areas_area_name_idx ON charity_market_areas (area_name);
