package com.example.project_charity.service;

import java.util.Arrays;
import java.util.Optional;

/** The market views a user can pick, e.g. ?view=popular. */
public enum MarketView {
    POPULAR, RISING;

    /** Case-insensitive; empty for null or unknown values, so callers decide how to handle bad input. */
    public static Optional<MarketView> parse(String value) {
        return Arrays.stream(values())
                .filter(view -> view.name().equalsIgnoreCase(value))
                .findFirst();
    }

    public String param() {
        return name().toLowerCase();
    }
}
