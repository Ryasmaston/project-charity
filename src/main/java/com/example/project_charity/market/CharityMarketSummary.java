package com.example.project_charity.market;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One charity's market data, in the same terms as user preferences.
 * classic: passes ClassicCharityPolicy. inGoodStanding: not insolvent, not in administration, accounts not
 * overdue or in double default. onOurApp: the charity has signed up here (charities.charity_number), so users can
 * donate to it. trustChecks: the checklist from TrustCheckEvaluator (only the checks in use).
 */
public record CharityMarketSummary(long registeredNumber, String name, String incomeBand, Long latestIncome,
                                   Long latestExpenditure, BigDecimal incomeChangePct,
                                   List<CharityCategory> categories, List<CharityBeneficiary> beneficiaries,
                                   List<OperatingArea> areas, boolean classic, boolean inGoodStanding,
                                   boolean onOurApp, Instant importedAt, List<TrustCheckResult> trustChecks) {
}
