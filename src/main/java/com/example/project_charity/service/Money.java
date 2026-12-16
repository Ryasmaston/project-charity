package com.example.project_charity.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

// Money is kept as whole pence (GBP). People see and type pounds, so this converts at the edges.
public final class Money {

    private static final BigDecimal PENCE_PER_POUND = BigDecimal.valueOf(100);

    private Money() {}

    // £12.5 -> 1250. Null when there's no amount or it has fractions of a penny (e.g. £1.001).
    public static Integer toPence(BigDecimal pounds) {
        if (pounds == null) {
            return null;
        }
        try {
            return pounds.multiply(PENCE_PER_POUND).intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    // 1250 -> "£12.50", 1000000 -> "£10,000.00"
    public static String format(int pence) {
        return format((long) pence);
    }

    public static String format(long pence) {
        return NumberFormat.getCurrencyInstance(Locale.UK).format(BigDecimal.valueOf(pence, 2));
    }

    // Gift Aid adds 25% of a donation (basic-rate tax on the gross amount), rounded down to the penny
    public static long giftAid(long pence) {
        return pence / 4;
    }
}
