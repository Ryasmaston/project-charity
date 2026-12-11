package com.example.project_charity.service;

import com.example.project_charity.repository.CharityWindowTotals;
import com.example.project_charity.repository.TransactionRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Market views of donation activity. "This week" is (now - 7 days, now],
 * "last week" is (now - 14 days, now - 7 days].
 */
@Service
public class MarketService {

    static final int MIN_DONATIONS_TO_RISE = 3;
    private static final Duration WEEK = Duration.ofDays(7);

    private final TransactionRepository transactionRepository;
    private final Clock clock;

    public MarketService(TransactionRepository transactionRepository, Clock clock) {
        this.transactionRepository = transactionRepository;
        this.clock = clock;
    }

    /** Most money raised this week; ties go to more donors, then name A to Z. */
    public List<TrendingCharity> getPopular(int limit) {
        return rank(weekOnWeek(),
                row -> row.penceThisWeek() > 0,
                Comparator.comparingLong(Row::penceThisWeek).reversed()
                        .thenComparing(Comparator.comparingLong(Row::donorsThisWeek).reversed())
                        .thenComparing(Row::name),
                limit);
    }

    /** Biggest percentage increase on last week, for charities that were already active and are busy now. */
    public List<TrendingCharity> getRising(int limit) {
        return rank(weekOnWeek(),
                row -> row.donationsThisWeek() >= MIN_DONATIONS_TO_RISE
                        && row.penceLastWeek() > 0
                        && row.penceThisWeek() > row.penceLastWeek(),
                Comparator.comparing(Row::percentChange, Comparator.reverseOrder())
                        .thenComparing(Row::name),
                limit);
    }

    private List<Row> weekOnWeek() {
        Instant now = Instant.now(clock);
        Instant weekAgo = now.minus(WEEK);
        List<CharityWindowTotals> thisWeek = transactionRepository.totalsBetween(weekAgo, now);
        Map<Long, CharityWindowTotals> lastWeek = transactionRepository.totalsBetween(weekAgo.minus(WEEK), weekAgo)
                .stream().collect(Collectors.toMap(CharityWindowTotals::charityId, Function.identity()));

        return thisWeek.stream().map(current -> {
            CharityWindowTotals previous = lastWeek.get(current.charityId());
            long penceLastWeek = previous == null ? 0 : previous.amountPence();
            return new Row(current.charityId(), current.name(), current.amountPence(), penceLastWeek,
                    current.donors(), current.donations(), percentChange(current.amountPence(), penceLastWeek));
        }).toList();
    }

    private static List<TrendingCharity> rank(List<Row> rows, Predicate<Row> include, Comparator<Row> order, int limit) {
        List<Row> ranked = rows.stream().filter(include).sorted(order).limit(limit).toList();
        List<TrendingCharity> result = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            Row row = ranked.get(i);
            result.add(new TrendingCharity(i + 1, row.charityId(), row.name(), row.penceThisWeek(),
                    row.penceLastWeek(), row.donorsThisWeek(), row.percentChange()));
        }
        return result;
    }

    /** (this - last) / last x 100, rounded half up to 1 decimal place; null when there were no donations last week. */
    static Double percentChange(long penceThisWeek, long penceLastWeek) {
        if (penceLastWeek == 0) {
            return null;
        }
        return BigDecimal.valueOf((penceThisWeek - penceLastWeek) * 100)
                .divide(BigDecimal.valueOf(penceLastWeek), 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private record Row(Long charityId, String name, long penceThisWeek, long penceLastWeek,
                       long donorsThisWeek, long donationsThisWeek, Double percentChange) {
    }
}
