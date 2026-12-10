package com.example.project_charity.market;

import com.example.project_charity.service.ClassicCharityPolicy;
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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spec 04: the columns the market indices need, filled during the import. Uses its own fixtures
 * (src/test/resources/market-indices) so spec 03's importer fixtures and counts stay as they were.
 * Today is 10 Dec 2026, so "the last 3 years" of returns are those due from 10 Dec 2023 to today.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MarketExtractImporter.class, MarketDataStore.class, MarketDataMapper.class, ClassicCharityPolicy.class,
        OperatingAreaCatalog.class, MarketIndexThresholds.class, MarketExtractImporterIndexColumnsTest.FixedClock.class})
class MarketExtractImporterIndexColumnsTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-10T05:30:00Z"), ZoneOffset.UTC);
        }
    }

    static final long LITTER_PICKERS = 2001;
    static final long LATE_LIONS = 2002;
    static final long OVERDUE_OTTERS = 2003;
    static final long NEWBIE = 2004;
    static final long GRANTS_TRUST = 2005;
    static final long CANCER_CURES = 2006;
    static final long OAK_FOUNDATION = 2007;

    @Autowired
    private MarketExtractImporter importer;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void runImport() throws IOException {
        importer.importFrom(MarketExtractImporterIndexColumnsTest::fixture);
    }

    @Test
    void giftAidComesFromTheCharityFileWithUnknownAsFalse() {
        assertThat(flag("gift_aid", LITTER_PICKERS)).isTrue();
        assertThat(flag("gift_aid", LATE_LIONS)).isFalse();
        assertThat(flag("gift_aid", OVERDUE_OTTERS)).as("null in the extract").isFalse();
    }

    @Test
    void filesOnTimeWhenEveryReturnDueInTheLastThreeYearsArrivedByItsDueDate() {
        assertThat(flag("files_on_time", LITTER_PICKERS))
                .as("on time, one on the due date itself; a late return from 2019 is outside the window").isTrue();
        assertThat(flag("files_on_time", LATE_LIONS)).as("received a day late").isFalse();
        assertThat(flag("files_on_time", OVERDUE_OTTERS)).as("due and never received").isFalse();
        assertThat(flag("files_on_time", NEWBIE)).as("no return due yet counts as not passed").isFalse();
        assertThat(flag("files_on_time", GRANTS_TRUST)).as("no history at all").isFalse();
    }

    @Test
    void keyPoliciesNeedBothSafeguardingAndComplaintsOnTheMainCharity() {
        assertThat(flag("has_key_policies", LITTER_PICKERS)).isTrue();
        assertThat(flag("has_key_policies", NEWBIE)).as("the other wording of both policies").isTrue();
        assertThat(flag("has_key_policies", LATE_LIONS)).as("complaints policy is on a linked charity").isFalse();
        assertThat(flag("has_key_policies", OVERDUE_OTTERS)).isFalse();
    }

    @Test
    void grantMakingTrustNeedsHowCode302AndATrustOrFoundationName() {
        assertThat(flag("grant_making_trust", GRANTS_TRUST)).isTrue();
        assertThat(flag("grant_making_trust", CANCER_CURES)).as("makes grants, but not named Trust").isFalse();
        assertThat(flag("grant_making_trust", OAK_FOUNDATION)).as("named Foundation, but no code 302").isFalse();
        assertThat(flag("grant_making_trust", LITTER_PICKERS)).isFalse();
    }

    @Test
    void whatCountCountsOnlyTheMainCharitysWhatCodes() {
        assertThat(number("what_count", LITTER_PICKERS)).as("112, 113; not Who 201 or a linked charity's 105")
                .isEqualTo(2);
        assertThat(number("what_count", LATE_LIONS)).isEqualTo(4);
        assertThat(number("what_count", OVERDUE_OTTERS)).isZero();
    }

    @Test
    void localAuthorityCountAndLocalOnlyComeFromTheAreas() {
        assertThat(number("local_authority_count", LITTER_PICKERS)).isEqualTo(2);
        assertThat(flag("local_only", LITTER_PICKERS)).isTrue();

        assertThat(number("local_authority_count", LATE_LIONS)).isEqualTo(1);
        assertThat(flag("local_only", LATE_LIONS)).as("also works Throughout London").isFalse();

        assertThat(number("local_authority_count", OVERDUE_OTTERS)).isZero();
        assertThat(flag("local_only", OVERDUE_OTTERS)).as("a country only").isFalse();

        assertThat(flag("local_only", NEWBIE)).as("no areas at all").isFalse();
    }

    @Test
    void theClassicAndIncomeRulesStillApply() {
        // spec 03 behaviour on the new fixtures: history incomes £18k -> £20k
        assertThat(jdbc.queryForObject("SELECT income_change_pct FROM charity_market_data WHERE registered_number = ?",
                Double.class, LITTER_PICKERS)).isEqualTo(11.1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_data", Integer.class)).isEqualTo(7);
    }

    private boolean flag(String column, long registeredNumber) {
        return jdbc.queryForObject("SELECT " + column + " FROM charity_market_data WHERE registered_number = ?",
                Boolean.class, registeredNumber);
    }

    private int number(String column, long registeredNumber) {
        return jdbc.queryForObject("SELECT " + column + " FROM charity_market_data WHERE registered_number = ?",
                Integer.class, registeredNumber);
    }

    static InputStream fixture(MarketExtractFile file) throws IOException {
        try (InputStream json = MarketExtractImporterIndexColumnsTest.class
                .getResourceAsStream("/market-indices/" + file.jsonName())) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                zip.putNextEntry(new ZipEntry(file.jsonName()));
                zip.write(json.readAllBytes());
            }
            return new ByteArrayInputStream(bytes.toByteArray());
        }
    }
}
