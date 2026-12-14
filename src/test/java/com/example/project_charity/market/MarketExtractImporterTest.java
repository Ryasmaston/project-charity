package com.example.project_charity.market;

import com.example.project_charity.service.ClassicCharityPolicy;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against the real project-charity-test Postgres database; each test is rolled back unless it says otherwise. */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MarketExtractImporter.class, MarketDataStore.class, MarketDataMapper.class, ClassicCharityPolicy.class,
        OperatingAreaCatalog.class, MarketIndexThresholds.class, MarketExtractImporterTest.FixedClock.class})
class MarketExtractImporterTest {

    static final Instant NOW = Instant.parse("2026-12-10T05:30:00Z");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MarketExtractImporter importer;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void importsOnlyRegisteredMainCharities() throws IOException {
        MarketImportResult result = importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(result.charities()).isEqualTo(4);
        assertThat(jdbc.queryForList("SELECT registered_number FROM charity_market_data ORDER BY 1", Long.class))
                .containsExactly(1001L, 1003L, 1004L, 1005L);
    }

    @Test
    void storesTheCharitysFiguresAndStatus() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        Map<String, Object> bees = jdbc.queryForMap("SELECT * FROM charity_market_data WHERE registered_number = 1001");
        assertThat(bees.get("name")).isEqualTo("SAVE THE BEES");
        assertThat(bees.get("date_of_registration").toString()).isEqualTo("2001-05-17");
        assertThat(bees.get("latest_year_end").toString()).isEqualTo("2026-03-31");
        assertThat(bees.get("latest_income")).isEqualTo(115_000L);
        assertThat(bees.get("latest_expenditure")).isEqualTo(99_000L);
        assertThat(bees.get("income_band")).isEqualTo("100k-250k");
        assertThat(bees.get("insolvent")).isEqualTo(false);
        assertThat(bees.get("in_administration")).isEqualTo(false);
        assertThat(bees.get("reporting_status")).isEqualTo("Submission Received");
        assertThat(bees.get("website")).isEqualTo("https://www.savethebees.org");
        assertThat(bees.get("classic")).isEqualTo(true);
        assertThat(bees.get("in_good_standing")).isEqualTo(true);
        assertThat(((Timestamp) bees.get("imported_at")).toInstant()).isEqualTo(NOW);
    }

    @Test
    void storesOnlyWhatAndWhoCodesLinkedToTheRightCharity() throws IOException {
        MarketImportResult result = importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(codes(1001)).containsExactly(111, 112, 201);
        assertThat(codes(1003)).containsExactly(108, 207);
        assertThat(codes(1004)).containsExactly(102, 201);
        assertThat(codes(1005)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_classifications", Integer.class)).isEqualTo(7);
        assertThat(result.classifications()).isEqualTo(7);
    }

    @Test
    void storesAreasByCatalogNameAndSkipsUnknownOnes() throws IOException {
        MarketImportResult result = importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(jdbc.queryForList(
                "SELECT area_name FROM charity_market_areas WHERE registered_number = 1001 ORDER BY 1", String.class))
                .containsExactly("Kenya", "Leeds City", "Throughout London");
        assertThat(jdbc.queryForList(
                "SELECT area_name FROM charity_market_areas WHERE registered_number = 1003", String.class))
                .containsExactly("Cardiff");
        assertThat(result.areas()).isEqualTo(4);
        assertThat(result.areasSkipped()).isEqualTo(1);
    }

    @Test
    void incomeChangeComesFromTheTwoLatestYearsOfAnnualReturnHistory() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        Map<String, Object> bees = jdbc.queryForMap(
                "SELECT previous_income, income_change_pct FROM charity_market_data WHERE registered_number = 1001");
        assertThat(bees.get("previous_income")).isEqualTo(100_000L);
        assertThat((BigDecimal) bees.get("income_change_pct")).isEqualByComparingTo("15.0");
    }

    @Test
    void incomeChangeIsNullWithOnlyOneYearOfHistory() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        Map<String, Object> church = jdbc.queryForMap(
                "SELECT previous_income, income_change_pct FROM charity_market_data WHERE registered_number = 1003");
        assertThat(church.get("previous_income")).isNull();
        assertThat(church.get("income_change_pct")).isNull();
    }

    @Test
    void incomeChangeIsNullForStaleAccounts() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        Map<String, Object> hall = jdbc.queryForMap(
                "SELECT previous_income, income_change_pct FROM charity_market_data WHERE registered_number = 1005");
        assertThat(hall.get("previous_income")).isEqualTo(1_000L);
        assertThat(hall.get("income_change_pct")).isNull();
    }

    @Test
    void classicUsesThePolicyWithStoredClassifications() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(flag("classic", 1001)).isTrue();
        assertThat(flag("classic", 1003)).as("religious-only What codes").isFalse();
        assertThat(flag("classic", 1004)).as("education + school name").isFalse();
        assertThat(flag("classic", 1005)).as("double default doesn't affect classic").isTrue();
    }

    @Test
    void inGoodStandingUsesInsolvencyAdministrationAndReportingStatus() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(flag("in_good_standing", 1001)).isTrue();
        assertThat(flag("in_good_standing", 1003)).as("not classic, but reports are in").isTrue();
        assertThat(flag("in_good_standing", 1004)).isTrue();
        assertThat(flag("in_good_standing", 1005)).as("double default").isFalse();
    }

    @Test
    void secondImportReplacesTheData() throws IOException {
        importer.importFrom(MarketExtractImporterTest::fixture);
        importer.importFrom(MarketExtractImporterTest::fixture);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_data", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_classifications", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_areas", Integer.class)).isEqualTo(4);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failurePartwayLeavesThePreviousDataUntouched() throws IOException {
        try {
            importer.importFrom(MarketExtractImporterTest::fixture);

            // The area file is read last, after the charities and classifications have been written
            MarketExtractImporter.ExtractFiles brokenAreas = file -> file == MarketExtractFile.AREA
                    ? zipped(file.jsonName(), "[{\"registered_charity_number\": 1001, ".getBytes())
                    : fixture(file);
            assertThatThrownBy(() -> importer.importFrom(brokenAreas)).isInstanceOf(Exception.class);

            assertThat(jdbc.queryForList("SELECT registered_number FROM charity_market_data ORDER BY 1", Long.class))
                    .containsExactly(1001L, 1003L, 1004L, 1005L);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_classifications", Integer.class))
                    .isEqualTo(7);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM charity_market_areas", Integer.class)).isEqualTo(4);
        } finally {
            jdbc.execute("TRUNCATE charity_market_areas, charity_market_classifications, charity_market_data");
        }
    }

    @Test
    void zipWithoutJsonIsRejected() {
        MarketExtractImporter.ExtractFiles noJson = file -> zipped("readme.txt", "nothing here".getBytes());

        assertThatThrownBy(() -> importer.importFrom(noJson)).isInstanceOf(IOException.class);
    }

    private List<Integer> codes(long registeredNumber) {
        return jdbc.queryForList("SELECT code FROM charity_market_classifications WHERE registered_number = ? ORDER BY 1",
                Integer.class, registeredNumber);
    }

    private boolean flag(String column, long registeredNumber) {
        return jdbc.queryForObject("SELECT " + column + " FROM charity_market_data WHERE registered_number = ?",
                Boolean.class, registeredNumber);
    }

    static InputStream fixture(MarketExtractFile file) throws IOException {
        try (InputStream json = MarketExtractImporterTest.class.getResourceAsStream("/market/" + file.jsonName())) {
            return zipped(file.jsonName(), json.readAllBytes());
        }
    }

    private static InputStream zipped(String entryName, byte[] content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(content);
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
