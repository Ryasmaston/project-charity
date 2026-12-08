# Register of Charities API – GET Operations (summary of v1.1)

Every route below is a GET. Most single-charity routes take two path parameters:

- `RegisteredNumber`: the charity's registered number (integer).
- `suffix`: `0` for the main charity; a number above 0 for a linked charity or subsidiary.

## Search
| Operation | Route | Returns |
|---|---|---|
| GetSearchCharityByName | `searchCharityName/{charityname}` | Charities matching a name |
| GetSearchCharityByRegDate | `searchCharityRegDate/{startDate}/{endDate}` | Charities registered in a date range |
| GetSearchCharityByRegNumber | `charityRegNumber/{RegisteredNumber}/{suffix}` | A charity found by its registered number |
| GetSearchCharityByRemDate | `searchCharityRemDate/{startDate}/{endDate}` | Charities removed in a date range |

## Overview
| Operation | Route | Returns |
|---|---|---|
| GetAllCharityDetailsV2 | `allcharitydetailsV2/{RegisteredNumber}/{suffix}` | Full details, including trustees, classifications and areas of operation |
| GetCharityDetails | `charitydetails/{RegisteredNumber}/{suffix}` | Main details |
| GetCharityDetailsMulti | `charitydetailsmulti/{RegisteredNumbers}` | Main details for several charities |

`GetAllCharityDetails` (V1) is **deprecated**. Use V2.

## Information
| Operation | Route | Returns |
|---|---|---|
| GetCharityAoOCountryContinent | `CharityAoOCountryContinent/{n}/{s}` | Countries and continents where the charity operates |
| GetCharityAoOLocalAuthority | `charityaoolocalauthority/{n}/{s}` | Local authorities where the charity operates |
| GetCharityAoORegion | `charityaooregion/{n}/{s}` | Regions where the charity operates |
| GetCharityAreaOfOperation | `charityareaofoperation/{n}/{s}` | All areas of operation |
| GetCharityCheckPrimaryGrants | `checkprimarygrants/{n}/{s}` | Whether the charity's main purpose is grant-making |
| GetCharityConstituency | `charityconstituency/{n}/{s}` | Parliamentary constituency of the public contact address |
| GetCharityContactInformation | `charitycontactinformation/{n}/{s}` | Address, phone, email and website |
| GetCharityOtherRegulators | `CharityOtherRegulators/{n}/{s}` | Other regulators that oversee the charity |
| GetCharityPolicyInformation | `charitypolicyinformation/{n}/{s}` | Policies the charity has in place |
| GetCharityTrusteeInformationV2 | `charitytrusteeinformationV2/{n}/{s}` | Trustees and the other charities they are linked to |
| GetCharityTrusteeNamesV2 | `charitytrusteenamesV2/{n}/{s}` | Trustee names |
| GetCharityWhoWhatHow | `charitywhowhathow/{n}/{s}` | Classifications (who, what, how) |

`GetCharityTrusteeInformation` and `GetCharityTrusteeNames` (V1) are **deprecated**. Use V2.

## Financial
| Operation | Route | Returns |
|---|---|---|
| GetCharityAccountArInformation | `charityaraccounts/{n}/{s}` | Annual Return and accounts submission details |
| GetCharityAssetsLiabilities | `charityassetsliabilities/{n}/{s}` | Latest assets and liabilities |
| GetCharityFinancialHistory | `charityfinancialhistory/{n}/{s}` | Financial history for the last 5 years |
| GetCharityOverview | `charityoverview/{n}/{s}` | Overview from the latest Annual Return |

## Governance
| Operation | Route | Returns |
|---|---|---|
| GetCharityGovernanceInformation | `charitygovernanceinformation/{n}/{s}` | Basic governance details |
| GetCharityGoverningDocument | `charitygoverningdocument/{n}/{s}` | Governing document, charitable objects and area of benefit |
| GetCharityLinkedCharities | `linkedcharities/{n}/{s}` | All charities linked to a main charity |
| GetCharityLinkedCharity | `linkedcharity/{n}/{s}` | One specific linked charity |
| GetCharityOtherNames | `charityothernames/{n}/{s}` | Working names and former names |
| GetCharityRegistrationHistory | `charityregistrationhistory/{n}/{s}` | Registration history |

## Regulatory
| Operation | Route | Returns |
|---|---|---|
| GetCharityCioDissolution | `ciodissolution/{n}/{s}` | Details of a CIO dissolution |
| GetCharityRegulatoryReport | `charityregulatoryreport/{n}/{s}` | Published regulatory reports |

## Aggregated (sector-wide, no charity number needed)
| Operation | Route | Returns |
|---|---|---|
| SectorDataGetTopN01Individual | `sectordatatop10/{listType}` | One top-10 list |
| SectorDataGetTop10All | `sectordatatop10` | All top-10 lists |
| SectorDataIncomeBand | `sectorincomeband` | Sector data split by income band |
| SectorDataIncomeCategory | `sectorincomecategory` | Sector data split by income category |
| SectorDataOverview | `sectoroverview` | Overview of the whole sector |
