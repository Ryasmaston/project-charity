package com.example.project_charity.market;

import java.util.Arrays;
import java.util.Optional;

/** Market search order: by name A-Z, or highest income / income change first (unknown values last). */
public enum MarketSort {
    NAME, INCOME, INCOME_CHANGE;

    /** Case-insensitive, e.g. "income_change". */
    public static Optional<MarketSort> parse(String value) {
        return Arrays.stream(values()).filter(s -> s.name().equalsIgnoreCase(value)).findFirst();
    }
}
