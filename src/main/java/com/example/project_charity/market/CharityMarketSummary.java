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
 * overdue or in double default. charityId: the charity's id in charities (matched on charity_number), so users
 * can save it; null if it has no row there. trustChecks: the checklist from TrustCheckEvaluator (only the checks
 * in use).
 */
public record CharityMarketSummary(long registeredNumber, String name, String incomeBand, Long latestIncome,
                                   Long latestExpenditure, BigDecimal incomeChangePct,
                                   List<CharityCategory> categories, List<CharityBeneficiary> beneficiaries,
                                   List<OperatingArea> areas, boolean classic, boolean inGoodStanding,
                                   Long charityId, Instant importedAt, List<TrustCheckResult> trustChecks) {
}
