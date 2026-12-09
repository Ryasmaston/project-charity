# Register of Charities API – Data Definitions (summary of v1.2)

This file describes the fields each operation returns. Dates are returned as strings. Many fields can be `null`.

## Differences seen in real API responses
The test fixtures in `src/test/resources/charitycommission/` are trimmed real responses. They differ from the docs in two ways:
- `latest_income` and `latest_expenditure` arrive as decimals (for example `339366903.0`), not integers.
- In `allcharitydetailsV2`, `constituency_name` is a list of `{ "constituency_name": "…" }` objects, not a single string.

## Key identifiers (used everywhere)
- **organisation_number** (int): unique to a single charity. This is the safest ID to use.
- **reg_charity_number** (int): the public registered number. Linked charities can share it.
- **group_subsid_suffix** / **charity_suffix** (int): `0` is the main charity; above 0 is a linked charity or subsidiary.
- **reg_status**: `R` = Registered, `RM` = Removed.

## Core charity record
Returned by GetCharityDetails, GetCharityDetailsMulti and GetAllCharityDetailsV2.

| Group | Fields |
|---|---|
| Identity | organisation_number, reg_charity_number, group_subsid_suffix, charity_name, charity_type (Previously excepted / CIO / Charitable company / Trust / Other), charity_co_reg_number (Companies House) |
| Status flags | insolvent, in_administration, prev_excepted_ind, cif_cdf_ind (CIF/CDF/null), cio_ind, cio_dissolution_ind, interim_manager_ind, date_of_interim_manager_appt |
| Registration | reg_status, date_of_registration, date_of_removal, removal_reason |
| Finances (latest) | latest_acc_fin_year_start_date, latest_acc_fin_year_end_date, latest_income, latest_expenditure |
| Contact | address_line_one … address_line_five, address_post_code, phone, email, web |
| Reporting | reporting_status (New, Removed, Submission Double Default, Submission Overdue, Submission Received, Submission Received Late, Suppressed) |
| Meta | last_modified_time |

**GetAllCharityDetailsV2** adds these arrays:
- `trustee_names[]`: organisation_number, trustee_name, trustee_id
- `who_what_where[]`: classification_code, classification_type, classification_desc
- `CharityAoOCountryContinent[]`: country, continent
- `CharityAoOLocalAuthority[]`: local_authority, metropolitan_county, welsh_ind
- `CharityAoORegion[]`: region
- `other_names[]`: other_name, name_type (`W` = working name, `O` = old name)
- `constituency_name`

## Search results
GetSearchCharityByName, ByRegDate, ByRegNumber and ByRemDate all return the same small record: organisation_number, reg_charity_number, group_subsid_suffix, charity_name, reg_status, date_of_registration, date_of_removal.

## Information operations
- **GetCharityContactInformation**: contact_address, phone, email, web (each may be null)
- **GetCharityConstituency**: constituency_name
- **GetCharityAreaOfOperation**: area_of_operation, geographic_area_type (Country / Local Authority / Region)
- **GetCharityAoOCountryContinent / LocalAuthority / Region**: same fields as the V2 arrays above
- **GetCharityCheckPrimaryGrants**: primary_purpose_grant_making (true or null)
- **GetCharityOtherRegulators**: regulator_desc (for example CQC, Ofsted, FCA, Homes England), regulator_web
- **GetCharityPolicyInformation**: policy_desc (Complaints handling, Conflicting interests, Investment, Paying staff, Risk management, Safeguarding vulnerable beneficiaries, Volunteer management)
- **GetCharityTrusteeInformationV2**: name, is_chair, date_of_appointment, trustee_id, plus details of the *other* charities the trustee serves (organisation_number, charity_name, reporting_status, reg_charity_number)
- **GetCharityTrusteeNamesV2**: organisation_number, trustee_name, trustee_id. A trustee_id stays the same across every charity that person serves.
- **GetCharityWhoWhatHow**: classification_code, classification_type, classification_desc. The values are listed in the reference data summary.

## Financial operations
- **GetCharityAccountArInformation**: title / document_name (Annual Return, or Accounts and TAR), reporting_period_year_end, date_received, date_due (10 months after the period ends), accounts_qualified, suppression_ind, suppression_type
- **GetCharityAssetsLiabilities**: fin_period_end_date, assets_own_use, assets_long_term_investment, defined_net_assets_pension, assets_other_assets, assets_total_liabilities
- **GetCharityFinancialHistory** (last 5 years):
  - Period details: ar_cycle_reference (for example `AR21`), financial_period_end_date, income, expenditure, consolidated_account, charity_only_account
  - Income breakdown: income_from_govt_contracts, income_from_govt_grants, inc_donations_and_legacies, inc_other_trading_activities, inc_charitable_activities, inc_endowments, inc_legacies, inc_investment, inc_other, inc_total
  - Spending breakdown: exp_charitable_activities, exp_raising_funds, exp_governance, exp_grants_institution, exp_investment_management, exp_other, exp_total
- **GetCharityOverview** (from the latest Annual Return):
  - `activities`: the trustees' own description of what the charity does. This is useful display text.
  - Income and spending: latest_income/expenditure plus the inc_* and exp_* breakdowns
  - People: volunteers, employees (full-time equivalent), trustees
  - Fundraising flags: raises_funds_from_public, professional_fundraiser, commercial_participator, and whether agreements are in place for each
  - Government funding: receive_govt_funding_contracts/grants, number_govt_contracts/grants, and the income from each
  - Trustee benefits: trustee_also_director, any_trustee_benefit, trustee_payments_*, trustee_resigned_employment
  - Pay: employees_over_60k, then a count of staff in each pay band from `band_60001_70000` up to `band_over_500000`
  - partb_income and partb_exenditure (sic): filled in only by charities with income over £500k

## Governance operations
- **GetCharityGovernanceInformation**: charity_type, charity_co_reg_number, gift_aid (registered with HMRC), has_land
- **GetCharityGoverningDocument**: governing_document_description, charitable_objects (what the charity was set up to do), area_of_benefit
- **GetCharityLinkedCharities / LinkedCharity**: charity_name, linked_organisation_number, main_organisation_number, reg_charity_number, charity_suffix, governing_document, charitable_objects, area_of_benefit
- **GetCharityOtherNames**: other_name, name_type (W/O)
- **GetCharityRegistrationHistory**: event_group (Registration / Asset transfer), reg_desc (for example Standard registration, CIO registration, Removed, Re-registered, Asset transfer in/out), reg_date, event_reason, assoc_organisation_number

## Regulatory operations
- **GetCharityCioDissolution**: organisation_number, date_cio_dissolution_notice
- **GetCharityRegulatoryReport**: organisation_number, report_name (Inquiry report, Official warning, Interim manager, Order, Scheme, and others), report_location (URL), date_published

## Sector (aggregated) operations
- **SectorDataGetTop10Individual / All**: type (the list name: Employees, Expenditure, Expenditure charitable activities, Expenditure growth, Income, Income growth, Investment gains, Investments, Overdue, Volunteers), order_no (1–10), charity identifiers, the full inc_*/exp_*/assets_* breakdown, income_growth, expenditure_growth, trustees, employees, volunteers, last_modified_time
- **SectorDataIncomeBand**: income_band (`range-0-to-5k` … `over-10m`), no_of_charities, totals and averages for income and spending, perc_of_charities/income/expenditure, the inc_*/exp_*/assets_* totals, staffing totals, tot_gross_income, tot_gross_expenditure, avg_gross_income
- **SectorDataIncomeCategory**: the same fields, grouped by income_category (Charitable activities, Donations and legacies, Investments, Other trading activities, No single category). Only charities with income over £500k are included; each one is placed in the category that makes up more than 70% of its income.
- **SectorDataOverview**: date_updated, number_of_main_charities, number_of_linked_charities, sector-wide income and spending, inc_*/exp_*/assets_* totals, growth figures, employees, volunteers, trustees, exp_on_income_generation, retained. Most breakdown figures cover only charities with income over £500k.

## Deprecated
GetAllCharityDetails, GetCharityTrusteeInformation and GetCharityTrusteeNames will be retired. Use the V2 versions.
