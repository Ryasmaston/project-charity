package com.example.project_charity.market;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import lombok.Builder;

import java.util.Set;

/**
 * What to search the market for. Every part is optional. Within one set a charity matches any of the values;
 * different parts must all match. Defaults: classic charities in good standing only, all charities (not just ones
 * on our app),
 * sorted by name, 50 results (at most 200).
 */
@Builder(toBuilder = true)
public record MarketFilter(Set<CharityCategory> categories, Set<CharityBeneficiary> beneficiaries,
                           Set<OperatingArea> areas, Long minIncome, Long maxIncome, Boolean classicOnly,
                           Boolean inGoodStandingOnly, Boolean onAppOnly, MarketSort sort, Integer limit) {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    public MarketFilter {
        categories = categories == null ? Set.of() : Set.copyOf(categories);
        beneficiaries = beneficiaries == null ? Set.of() : Set.copyOf(beneficiaries);
        areas = areas == null ? Set.of() : Set.copyOf(areas);
        classicOnly = classicOnly == null || classicOnly;
        inGoodStandingOnly = inGoodStandingOnly == null || inGoodStandingOnly;
        onAppOnly = onAppOnly != null && onAppOnly;
        sort = sort == null ? MarketSort.NAME : sort;
        limit = limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT);
    }
}
