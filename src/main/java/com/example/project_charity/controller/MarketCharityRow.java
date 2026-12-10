package com.example.project_charity.controller;

import com.example.project_charity.market.CharityMarketSummary;
import com.example.project_charity.market.TrustCheckResult;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;

import java.util.List;

/** One charity in a market list, ready to show (templates/markets/fragments.html :: charityRow). */
public record MarketCharityRow(String name, String profileUrl, String sizeBand, String latestIncome,
                               String incomeChange, List<String> categories, String moreCategories,
                               List<String> areas, String moreAreas, String trustSummary, List<Check> checks,
                               boolean onOurApp) {

    static final int CATEGORIES_SHOWN = 3;
    static final int AREAS_SHOWN = 2;

    /** One trust check, shown as ✓ or ✗ with its name. */
    public record Check(String name, boolean passed) {
    }

    public static MarketCharityRow from(CharityMarketSummary charity) {
        List<String> categories = charity.categories().stream().map(CharityCategory::getLabel).toList();
        List<String> areas = charity.areas().stream().map(OperatingArea::name).toList();
        List<TrustCheckResult> checks = charity.trustChecks();
        long passed = checks.stream().filter(TrustCheckResult::passed).count();
        return new MarketCharityRow(
                charity.name(),
                "/charities/" + charity.registeredNumber(),
                MarketFormat.sizeBand(charity.incomeBand()),
                MarketFormat.money(charity.latestIncome()),
                MarketFormat.percentChange(charity.incomeChangePct()),
                categories.stream().limit(CATEGORIES_SHOWN).toList(),
                MarketFormat.more(categories.size(), CATEGORIES_SHOWN),
                areas.stream().limit(AREAS_SHOWN).toList(),
                MarketFormat.more(areas.size(), AREAS_SHOWN),
                passed + " of " + checks.size() + " trust checks",
                checks.stream().map(c -> new Check(c.check().getLabel(), c.passed())).toList(),
                charity.onOurApp());
    }
}
