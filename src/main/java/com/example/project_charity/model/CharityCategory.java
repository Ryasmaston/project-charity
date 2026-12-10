package com.example.project_charity.model;

import java.util.Arrays;
import java.util.Optional;

// What a charity does: the Charity Commission's "What" classifications (see docs/api_reference_data_summary.md)
public enum CharityCategory {
    GENERAL("101", "General charitable purposes"),
    EDUCATION("102", "Education / training"),
    HEALTH("103", "The advancement of health or saving of lives"),
    DISABILITY("104", "Disability"),
    POVERTY("105", "The prevention or relief of poverty"),
    OVERSEAS_AID("106", "Overseas aid / famine relief"),
    HOUSING("107", "Accommodation / housing"),
    RELIGION("108", "Religious activities"),
    ARTS("109", "Arts / culture / heritage / science"),
    SPORT("110", "Amateur sport"),
    ANIMALS("111", "Animals"),
    ENVIRONMENT("112", "Environment / conservation / heritage"),
    COMMUNITY("113", "Economic / community development / employment"),
    ARMED_FORCES("114", "Armed forces / emergency service efficiency"),
    HUMAN_RIGHTS("115", "Human rights / religious or racial harmony / equality or diversity"),
    RECREATION("116", "Recreation"),
    OTHER("117", "Other charitable purposes");

    private final String code;
    private final String label;

    CharityCategory(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Optional<CharityCategory> fromCode(String code) {
        return Arrays.stream(values()).filter(c -> c.code.equals(code)).findFirst();
    }
}
