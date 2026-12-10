package com.example.project_charity.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** How the market pages show numbers. Shared by the Markets pages (05a, 05b), so React can copy one place. */
public final class MarketFormat {

    /** Shown when a value is unknown. */
    static final String UNKNOWN = "–";

    private static final DecimalFormatSymbols UK = DecimalFormatSymbols.getInstance(Locale.UK);

    private MarketFormat() {
    }

    /** e.g. "£44,980" */
    public static String money(Long pounds) {
        return pounds == null ? UNKNOWN : "£" + new DecimalFormat("#,##0", UK).format(pounds);
    }

    /** e.g. "+17.9%", "−14.1%" (a real minus sign), "0.0%" */
    public static String percentChange(BigDecimal pct) {
        if (pct == null) {
            return UNKNOWN;
        }
        String digits = new DecimalFormat("#,##0.0", UK).format(pct.abs().setScale(1, RoundingMode.HALF_UP));
        String sign = switch (pct.signum()) {
            case 1 -> "+";
            case -1 -> "−";
            default -> "";
        };
        return sign + digits + "%";
    }

    /** The Commission's income band in friendly form: "10k-25k" becomes "£10k–£25k", "over-10m" "Over £10m". */
    public static String sizeBand(String band) {
        if (band == null) {
            return UNKNOWN;
        }
        if (band.startsWith("over-")) {
            return "Over £" + band.substring("over-".length());
        }
        String[] limits = band.split("-", 2);
        return "£" + limits[0] + "–£" + limits[1];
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
