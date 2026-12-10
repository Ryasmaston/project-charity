package com.example.project_charity.market;

import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.service.UserPreferences;

/**
 * One index definition. Its rules are its kind's (see MarketIndexStore and MarketMethodology); a cause index also
 * has its category. Personal indices (For You, Local Heroes) need a user account's saved preferences.
 */
public record MarketIndex(String id, String name, String description, Kind kind, CharityCategory category) {

    public enum Kind { HIDDEN_GEMS, SMALL_AND_GROWING, CAUSE, WELL_RUN, FOR_YOU, LOCAL_HEROES }

    public boolean personal() {
        return kind == Kind.FOR_YOU || kind == Kind.LOCAL_HEROES;
    }

    /** For You is built from the user's categories, Local Heroes from their areas; other indices need nothing. */
    public boolean needsPreferences(UserPreferences prefs) {
        return switch (kind) {
            case FOR_YOU -> prefs.what().isEmpty();
            case LOCAL_HEROES -> prefs.where().isEmpty();
            default -> false;
        };
    }
}
