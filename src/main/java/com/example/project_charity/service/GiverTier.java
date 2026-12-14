package com.example.project_charity.service;

/**
 * A user's giver tier, from the Getting started steps (Bronze) and how much they've given (GiverTierThresholds). Shown as a ring around the
 * balance badge in the header and the "Total given" tile on Your giving; the colours are in static/css/tiers.css.
 */
public enum GiverTier {
    NONE(null, null),
    BRONZE("Bronze", "You've taken your first slice of giving, and tried every part of it."),
    SILVER("Silver", "Your daily slice: giving is part of your everyday."),
    GOLD("Gold", "You're the golden crust that holds good causes together."),
    DIAMOND("Diamond", "The whole pie: a cornerstone of the causes you care about.");

    private final String name;
    private final String tagline;

    GiverTier(String name, String tagline) {
        this.name = name;
        this.tagline = tagline;
    }

    /** e.g. "Gold"; null for NONE */
    public String getName() {
        return name;
    }

    /** e.g. "Gold giver"; null for NONE */
    public String getLabel() {
        return name == null ? null : name + " giver";
    }

    /** What the tier means, in a line; null for NONE. Shown on Your giving's tier ladder and when a tier is reached. */
    public String getTagline() {
        return tagline;
    }

    /** The ring's CSS class, e.g. "tier-gold"; null for NONE (no ring) */
    public String getCssClass() {
        return name == null ? null : "tier-" + name.toLowerCase();
    }
}
