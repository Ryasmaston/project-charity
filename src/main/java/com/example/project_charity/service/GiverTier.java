package com.example.project_charity.service;

/**
 * A user's giver tier, from how much they've given in total (GiverTierThresholds). Shown as a ring around the
 * balance badge in the header and the "Total given" tile on Your giving; the colours are in static/css/tiers.css.
 */
public enum GiverTier {
    NONE(null),
    BRONZE("Bronze"),
    SILVER("Silver"),
    GOLD("Gold"),
    DIAMOND("Diamond");

    private final String name;

    GiverTier(String name) {
        this.name = name;
    }

    /** e.g. "Gold"; null for NONE */
    public String getName() {
        return name;
    }

    /** e.g. "Gold giver"; null for NONE */
    public String getLabel() {
        return name == null ? null : name + " giver";
    }

    /** The ring's CSS class, e.g. "tier-gold"; null for NONE (no ring) */
    public String getCssClass() {
        return name == null ? null : "tier-" + name.toLowerCase();
    }
}
