package com.example.project_charity.controller;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** How the market pages show numbers. Shared by the Markets pages (05a, 05b), so React can copy one place. */
public final class MarketFormat {

    private static final DecimalFormatSymbols UK = DecimalFormatSymbols.getInstance(Locale.UK);

    private MarketFormat() {
    }

    /** "+2 more" when only some of total items are shown; null when all are. */
    public static String more(int total, int shown) {
        return total > shown ? "+" + (total - shown) + " more" : null;
    }

    /** e.g. "43,551 charities", "1 charity" */
    public static String charityCount(int count) {
        return new DecimalFormat("#,##0", UK).format(count) + (count == 1 ? " charity" : " charities");
    }
}
