package com.example.project_charity.market;

import com.example.project_charity.service.OperatingAreaCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The methodology and the rules read the same MarketIndexThresholds: change market.index.* properties and both
 * change. Uses the real Spring wiring, so the properties are bound as in the app.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "market.index.hidden-gems.max-income=50000",
        "market.index.trust.checks-in-use=FILES_ON_TIME,KEY_POLICIES"
})
@Import({MarketIndexThresholds.class, MarketMethodology.class, MarketIndexService.class, MarketIndexStore.class,
        MarketIndexCatalog.class, MarketDataService.class, MarketDataStore.class, TrustCheckEvaluator.class,
        OperatingAreaCatalog.class, MarketMethodologyPropertyTest.FixedClock.class})
class MarketMethodologyPropertyTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    static final long FIFTY_K = 7_000_001L;
    static final long SIXTY_K = 7_000_002L;

    @Autowired
    private MarketMethodology methodology;

    @Autowired
    private MarketIndexService indices;

    @Autowired
    private MarketDataStore store;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        store.truncateAll();
        insert(FIFTY_K, 50_000);
        insert(SIXTY_K, 60_000);
    }

    private void insert(long number, long income) {
        jdbc.update("""
                INSERT INTO charity_market_data (registered_number, name, date_of_registration, latest_year_end,
                  latest_income, classic, in_good_standing, imported_at, what_count, files_on_time, has_key_policies)
                VALUES (?, ?, ?, ?, ?, true, true, ?, 1, true, false)""",
                number, "CHARITY " + number, LocalDate.of(2001, 1, 1), LocalDate.of(2026, 3, 31), income,
                Timestamp.from(Instant.parse("2026-12-10T04:30:00Z")));
        // every index needs a What category other than General / Other: Animals
        jdbc.update("INSERT INTO charity_market_classifications (registered_number, code) VALUES (?, 111)", number);
    }

    @Test
    void hiddenGemsMaxIncomeChangesTheRuleAndTheMethodology() {
        assertThat(indices.getIndex("hidden-gems", 50, Optional.empty()).orElseThrow().charities())
                .extracting(CharityMarketSummary::registeredNumber).containsExactly(FIFTY_K);
        assertThat(methodology.methodology().indices()).filteredOn(i -> i.id().equals("hidden-gems"))
                .singleElement().satisfies(i -> assertThat(i.rules()).anyMatch(r -> r.contains("£1,000 to £50,000")));
    }

    @Test
    void checksInUseChangeTheChecklistsWellRunAndTheMethodology() {
        CharityMarketSummary charity = indices.getIndex("hidden-gems", 50, Optional.empty()).orElseThrow()
                .charities().getFirst();

        assertThat(charity.trustChecks()).containsExactly(new TrustCheckResult(TrustCheck.FILES_ON_TIME, true),
                new TrustCheckResult(TrustCheck.KEY_POLICIES, false));
        assertThat(methodology.methodology().trustChecksInUse())
                .containsExactly(TrustCheck.FILES_ON_TIME, TrustCheck.KEY_POLICIES);
        // one of two checks failed: still Well-Run (all but one)
        assertThat(indices.getIndex("well-run", 50, Optional.empty()).orElseThrow().charities()).hasSize(2);
    }
}
