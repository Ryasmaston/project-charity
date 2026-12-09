package com.example.project_charity.service;

import java.util.Arrays;
import java.util.Optional;

/** How the public pies on /pies are ordered, e.g. ?view=popular. */
public enum PublicPieSort {
    POPULAR, NEW;

    /** Case-insensitive; empty for null or unknown values, so callers decide how to handle bad input. */
    public static Optional<PublicPieSort> parse(String value) {
        return Arrays.stream(values())
                .filter(sort -> sort.name().equalsIgnoreCase(value))
                .findFirst();
    }

    public String param() {
        return name().toLowerCase();
    }
}
