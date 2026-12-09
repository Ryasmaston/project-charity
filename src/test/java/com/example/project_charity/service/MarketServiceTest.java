package com.example.project_charity.service;

import com.example.project_charity.repository.CharityWindowTotals;
import com.example.project_charity.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant WEEK_AGO = Instant.parse("2026-12-02T12:00:00Z");
    private static final Instant TWO_WEEKS_AGO = Instant.parse("2026-11-25T12:00:00Z");

    private TransactionRepository transactionRepository;
    private MarketService marketService;

    @BeforeEach
    void setUp() {
        transactionRepository = mock(TransactionRepository.class);
        marketService = new MarketService(transactionRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void thisWeek(CharityWindowTotals... totals) {
        when(transactionRepository.totalsBetween(WEEK_AGO, NOW)).thenReturn(List.of(totals));
    }

    private void lastWeek(CharityWindowTotals... totals) {
        when(transactionRepository.totalsBetween(TWO_WEEKS_AGO, WEEK_AGO)).thenReturn(List.of(totals));
    }

    private static CharityWindowTotals totals(long id, String name, long points, long donors, long donations) {
        return new CharityWindowTotals(id, name, points, donors, donations);
    }

    // Popular

    @Test
    void serviceQueriesThisWeekAndLastWeekFromClock() {
        thisWeek();
        lastWeek();

        marketService.getPopular(10);

        verify(transactionRepository).totalsBetween(WEEK_AGO, NOW);
        verify(transactionRepository).totalsBetween(TWO_WEEKS_AGO, WEEK_AGO);
    }

    @Test
    void popularOrdersByPointsThenDonorsThenName() {
        thisWeek(
                totals(1, "Zebra Trust", 100, 2, 2),
                totals(2, "Big Giver", 500, 1, 1),
                totals(3, "Many Donors", 100, 5, 5),
                totals(4, "Apple Trust", 100, 2, 2));
        lastWeek();

        List<TrendingCharity> result = marketService.getPopular(10);

        assertThat(result).extracting(TrendingCharity::name)
                .containsExactly("Big Giver", "Many Donors", "Apple Trust", "Zebra Trust");
        assertThat(result).extracting(TrendingCharity::rank).containsExactly(1, 2, 3, 4);
    }

    @Test
    void popularExcludesCharitiesWithNoPointsThisWeek() {
        thisWeek(totals(1, "Active", 10, 1, 1), totals(2, "Zero", 0, 1, 1));
        lastWeek(totals(3, "Last Week Only", 50, 1, 1));

        assertThat(marketService.getPopular(10)).extracting(TrendingCharity::name).containsExactly("Active");
    }

    @Test
    void popularRespectsLimit() {
        thisWeek(totals(1, "A", 30, 1, 1), totals(2, "B", 20, 1, 1), totals(3, "C", 10, 1, 1));
        lastWeek();

        assertThat(marketService.getPopular(2)).extracting(TrendingCharity::name).containsExactly("A", "B");
    }

    @Test
    void popularPercentChangeIsNullWithoutPointsLastWeek() {
        thisWeek(totals(1, "New", 10, 1, 1), totals(2, "Old", 20, 1, 1));
        lastWeek(totals(2, "Old", 10, 1, 1));

        List<TrendingCharity> result = marketService.getPopular(10);

        assertThat(result.get(0)).isEqualTo(new TrendingCharity(1, 2L, "Old", 20, 10, 1, 100.0));
        assertThat(result.get(1)).isEqualTo(new TrendingCharity(2, 1L, "New", 10, 0, 1, null));
    }

    // Rising

    @Test
    void risingExcludesFewerThanThreeDonations() {
        thisWeek(totals(1, "Two Donations", 100, 2, 2), totals(2, "Three Donations", 100, 1, 3));
        lastWeek(totals(1, "Two Donations", 10, 1, 1), totals(2, "Three Donations", 10, 1, 1));

        assertThat(marketService.getRising(10)).extracting(TrendingCharity::name)
                .containsExactly("Three Donations");
    }

    @Test
    void risingExcludesZeroPointsLastWeek() {
        thisWeek(totals(1, "Brand New", 100, 3, 3), totals(2, "Returning", 100, 3, 3));
        lastWeek(totals(2, "Returning", 50, 1, 1));

        assertThat(marketService.getRising(10)).extracting(TrendingCharity::name).containsExactly("Returning");
    }

    @Test
    void risingExcludesFlatOrFallingCharities() {
        thisWeek(totals(1, "Flat", 50, 3, 3), totals(2, "Falling", 40, 3, 3), totals(3, "Up", 60, 3, 3));
        lastWeek(totals(1, "Flat", 50, 1, 1), totals(2, "Falling", 50, 1, 1), totals(3, "Up", 50, 1, 1));

        assertThat(marketService.getRising(10)).extracting(TrendingCharity::name).containsExactly("Up");
    }

    @Test
    void risingOrdersByPercentChange() {
        thisWeek(totals(1, "Doubled", 200, 3, 3), totals(2, "Tripled", 30, 3, 3), totals(3, "Bit Up", 110, 3, 3));
        lastWeek(totals(1, "Doubled", 100, 1, 1), totals(2, "Tripled", 10, 1, 1), totals(3, "Bit Up", 100, 1, 1));

        List<TrendingCharity> result = marketService.getRising(10);

        assertThat(result).extracting(TrendingCharity::name).containsExactly("Tripled", "Doubled", "Bit Up");
        assertThat(result).extracting(TrendingCharity::rank).containsExactly(1, 2, 3);
        assertThat(result).extracting(TrendingCharity::percentChange).containsExactly(200.0, 100.0, 10.0);
    }

    @Test
    void risingRespectsLimit() {
        thisWeek(totals(1, "A", 30, 3, 3), totals(2, "B", 20, 3, 3));
        lastWeek(totals(1, "A", 10, 1, 1), totals(2, "B", 10, 1, 1));

        assertThat(marketService.getRising(1)).extracting(TrendingCharity::name).containsExactly("A");
    }

    @Test
    void percentChangeIsRoundedToOneDecimalPlace() {
        // 3 -> 4 is 33.333...%, 6 -> 7 is 16.666...%, 8 -> 9 is 12.5% exactly, 16 -> 17 is 6.25% (rounds half up)
        thisWeek(totals(1, "A", 4, 3, 3), totals(2, "B", 7, 3, 3), totals(3, "C", 9, 3, 3), totals(4, "D", 17, 3, 3));
        lastWeek(totals(1, "A", 3, 1, 1), totals(2, "B", 6, 1, 1), totals(3, "C", 8, 1, 1), totals(4, "D", 16, 1, 1));

        assertThat(marketService.getRising(10)).extracting(TrendingCharity::percentChange)
                .containsExactly(33.3, 16.7, 12.5, 6.3);
    }

    @Test
    void percentChangeIsNegativeForFallingPopularCharity() {
        thisWeek(totals(1, "Falling", 2, 1, 1));
        lastWeek(totals(1, "Falling", 3, 1, 1));

        assertThat(marketService.getPopular(10).get(0).percentChange()).isEqualTo(-33.3);
    }
}
