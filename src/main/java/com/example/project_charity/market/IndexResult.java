package com.example.project_charity.market;

import java.util.List;

/**
 * An index's charities, in its order, each with its trust checklist. needsPreferences: a personal index whose
 * user hasn't saved what it needs (categories for For You, areas for Local Heroes), or a charity account; then
 * charities is empty.
 */
public record IndexResult(String id, String name, String description, boolean personal, boolean needsPreferences,
                          List<CharityMarketSummary> charities) {
}
