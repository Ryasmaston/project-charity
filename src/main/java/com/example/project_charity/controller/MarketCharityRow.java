package com.example.project_charity.controller;

import com.example.project_charity.model.CharityInitials;
import com.example.project_charity.model.CharityNames;
import com.example.project_charity.market.CharityMarketSummary;
import com.example.project_charity.market.TrustCheckResult;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;

import java.util.List;
import java.util.Set;

/**
 * One charity in a Discover list, ready to show (templates/discover/fragments.html :: charityRow). charityId is its
 * charities.id for the Save button (null if it has no charities row yet, before the first register import, so no
 * Save); saved: the user has saved it. registeredNumber is for its circle's logo.
 */
public record MarketCharityRow(String name, long registeredNumber, String profileUrl, List<String> categories, String moreCategories,
                               List<String> areas, String moreAreas, String trustSummary, List<Check> checks,
                               Long charityId, boolean saved) {

    static final int CATEGORIES_SHOWN = 3;
    static final int AREAS_SHOWN = 1;

    /** For the charity's circle by its name */
    public String initials() {
        return CharityInitials.of(name);
    }

    /** One trust check, shown as ✓ or ✗ with its name. */
    public record Check(String name, boolean passed) {
    }

    /** savedIds: the charities.id of every charity the user has saved */
    public static MarketCharityRow from(CharityMarketSummary charity, Set<Long> savedIds) {
        List<String> categories = charity.categories().stream().map(CharityCategory::getShortName).toList();
        List<String> areas = charity.areas().stream().map(OperatingArea::name).toList();
        List<TrustCheckResult> checks = charity.trustChecks();
        long passed = checks.stream().filter(TrustCheckResult::passed).count();
        return new MarketCharityRow(
                CharityNames.display(charity.name()),
                charity.registeredNumber(),
                "/charities/" + charity.registeredNumber(),
                categories.stream().limit(CATEGORIES_SHOWN).toList(),
                MarketFormat.more(categories.size(), CATEGORIES_SHOWN),
                areas.stream().limit(AREAS_SHOWN).toList(),
                MarketFormat.more(areas.size(), AREAS_SHOWN),
                passed + " of " + checks.size() + " trust checks",
                checks.stream().map(c -> new Check(c.check().getLabel(), c.passed())).toList(),
                charity.charityId(),
                charity.charityId() != null && savedIds.contains(charity.charityId()));
    }
}
