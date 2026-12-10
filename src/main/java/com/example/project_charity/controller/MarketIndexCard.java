package com.example.project_charity.controller;

import java.util.List;

/**
 * One box on the Discover home: a list's first few charities. needsPreferences means the user hasn't saved what a
 * personal list needs, so the box links to /profile instead (and rows is empty).
 */
public record MarketIndexCard(String id, String name, String description, List<MarketCharityRow> rows,
                              boolean needsPreferences) {
}
