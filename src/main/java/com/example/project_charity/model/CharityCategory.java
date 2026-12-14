package com.example.project_charity.model;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

// What a charity does: the Charity Commission's "What" classifications (see docs/api_reference_data_summary.md).
// Each has the Register's label (the methodology page), and the short name and URL slug used everywhere else.
public enum CharityCategory {
    GENERAL("101", "General charitable purposes", "General", "general"),
    EDUCATION("102", "Education / training", "Education", "education"),
    HEALTH("103", "The advancement of health or saving of lives", "Health", "health"),
    DISABILITY("104", "Disability", "Disability", "disability"),
    POVERTY("105", "The prevention or relief of poverty", "Poverty", "poverty"),
    OVERSEAS_AID("106", "Overseas aid / famine relief", "Overseas Aid", "overseas-aid"),
    HOUSING("107", "Accommodation / housing", "Housing", "housing"),
    RELIGION("108", "Religious activities", "Faith", "faith"),
    ARTS("109", "Arts / culture / heritage / science", "Arts & Culture", "arts-and-culture"),
    SPORT("110", "Amateur sport", "Sport", "sport"),
    ANIMALS("111", "Animals", "Animals", "animals"),
    ENVIRONMENT("112", "Environment / conservation / heritage", "Environment", "environment"),
    COMMUNITY("113", "Economic / community development / employment", "Community", "community"),
    ARMED_FORCES("114", "Armed forces / emergency service efficiency", "Forces & Veterans", "forces-and-veterans"),
    HUMAN_RIGHTS("115", "Human rights / religious or racial harmony / equality or diversity", "Human Rights",
            "human-rights"),
    RECREATION("116", "Recreation", "Leisure", "leisure"),
    OTHER("117", "Other charitable purposes", "Other", "other");

    private final String code;
    private final String label;
    private final String shortName;
    private final String slug;

    CharityCategory(String code, String label, String shortName, String slug) {
        this.code = code;
        this.label = label;
        this.shortName = shortName;
        this.slug = slug;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /** e.g. Faith for RELIGION */
    public String getShortName() {
        return shortName;
    }

    /** A cause's part of its Discover URL, e.g. faith, arts-and-culture */
    public String getSlug() {
        return slug;
    }

    public static Optional<CharityCategory> fromCode(String code) {
        return Arrays.stream(values()).filter(c -> c.code.equals(code)).findFirst();
    }

    /**
     * The 15 causes users can choose, in Discover's grid order (Discover and the preferences form): every category
     * except GENERAL and OTHER, which don't say what a charity does.
     */
    public static List<CharityCategory> causes() {
        return Arrays.stream(values()).filter(c -> c != GENERAL && c != OTHER).toList();
    }
}
