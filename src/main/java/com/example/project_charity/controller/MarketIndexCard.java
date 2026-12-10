package com.example.project_charity.controller;

/**
 * One card on the Markets home. count is null for personal cards; needsPreferences means the user hasn't saved
 * what a personal index needs, so the card links to /profile instead.
 */
public record MarketIndexCard(String id, String name, String description, String count, boolean needsPreferences) {
}
