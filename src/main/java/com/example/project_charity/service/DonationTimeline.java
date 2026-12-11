package com.example.project_charity.service;

import com.example.project_charity.model.Transaction;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * A charity's donations bucketed over time, for the dashboard charts: the last 30 days by day and the last
 * 12 months by month (UK time). Each point has the amount raised in it and the running total at its end
 * (counting every donation before it too, so the line starts at what was already raised). Amounts in pence.
 */
public record DonationTimeline(List<Point> daily, List<Point> monthly) {

    public static final ZoneId ZONE = ZoneId.of("Europe/London");
    static final int DAYS = 30;
    static final int MONTHS = 12;

    private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("d MMM", Locale.UK);
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yyyy", Locale.UK);

    public record Point(String label, long raisedPence, int donations, long cumulativePence) {}

    public static DonationTimeline of(List<Transaction> donations, Instant now) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        List<LocalDate> days = new ArrayList<>();
        for (int i = DAYS - 1; i >= 0; i--) {
            days.add(today.minusDays(i));
        }
        List<YearMonth> months = new ArrayList<>();
        for (int i = MONTHS - 1; i >= 0; i--) {
            months.add(YearMonth.from(today).minusMonths(i));
        }
        return new DonationTimeline(
                buckets(donations, days, d -> d, DAY_LABEL::format),
                buckets(donations, months, YearMonth::from, MONTH_LABEL::format));
    }

    // One point per period; a donation counts towards the period its UK date falls in
    private static <P extends Comparable<? super P>> List<Point> buckets(List<Transaction> donations, List<P> periods,
                                                                          Function<LocalDate, P> periodOf,
                                                                          Function<P, String> label) {
        P first = periods.getFirst();
        long before = 0;
        long[] raised = new long[periods.size()];
        int[] counts = new int[periods.size()];
        for (Transaction t : donations) {
            if (t.getCreatedAt() == null || t.getAmountPence() == null) {
                continue;
            }
            P period = periodOf.apply(t.getCreatedAt().atZone(ZONE).toLocalDate());
            if (period.compareTo(first) < 0) {
                before += t.getAmountPence();
                continue;
            }
            int i = periods.indexOf(period);
            if (i >= 0) {
                raised[i] += t.getAmountPence();
                counts[i]++;
            }
        }
        List<Point> points = new ArrayList<>();
        long running = before;
        for (int i = 0; i < periods.size(); i++) {
            running += raised[i];
            points.add(new Point(label.apply(periods.get(i)), raised[i], counts[i], running));
        }
        return points;
    }
}
