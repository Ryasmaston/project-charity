package com.example.project_charity.market;

import com.example.project_charity.model.OperatingArea;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The charity_market_* tables. The write methods don't open transactions of their own: the importer
 * runs them all inside one transaction, so a failed import leaves the previous data in place.
 */
@Repository
public class MarketDataStore {

    static final int BATCH_SIZE = 1_000;

    /** One charity_market_data row. */
    record CharityRecord(long registeredNumber, String name, LocalDate dateOfRegistration, LocalDate latestYearEnd,
                         Long latestIncome, Long latestExpenditure, Long previousIncome, BigDecimal incomeChangePct,
                         String incomeBand, Boolean insolvent, Boolean inAdministration, String reportingStatus,
                         boolean classic, boolean inGoodStanding, Instant importedAt, boolean giftAid,
                         boolean filesOnTime, boolean hasKeyPolicies) {
    }

    record ClassificationRecord(long registeredNumber, int code) {
    }

    record AreaRecord(long registeredNumber, String areaName) {
    }

    /** One charity's market data as read back, without its codes and areas. */
    record MarketRow(long registeredNumber, String name, String incomeBand, Long latestIncome, Long latestExpenditure,
                     BigDecimal incomeChangePct, boolean classic, boolean inGoodStanding, Long charityId,
                     Instant importedAt, LocalDate dateOfRegistration, boolean filesOnTime, boolean hasKeyPolicies,
                     boolean giftAid) {

        TrustCheckEvaluator.TrustFacts trustFacts() {
            return new TrustCheckEvaluator.TrustFacts(filesOnTime, hasKeyPolicies, dateOfRegistration, giftAid,
                    incomeChangePct, inGoodStanding);
        }
    }

    private static final String INSERT_CHARITY = """
            INSERT INTO charity_market_data (registered_number, name, date_of_registration, latest_year_end,
              latest_income, latest_expenditure, previous_income, income_change_pct, income_band, insolvent,
              in_administration, reporting_status, classic, in_good_standing, imported_at, gift_aid, files_on_time,
              has_key_policies)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (registered_number) DO NOTHING""";

    private static final String INSERT_CLASSIFICATION =
            "INSERT INTO charity_market_classifications (registered_number, code) VALUES (?, ?) ON CONFLICT DO NOTHING";

    private static final String INSERT_AREA =
            "INSERT INTO charity_market_areas (registered_number, area_name) VALUES (?, ?) ON CONFLICT DO NOTHING";

    private static final String CLASSIC_WITH_CODES = """
            SELECT m.registered_number, m.name,
                   COALESCE(array_agg(c.code::int) FILTER (WHERE c.code IS NOT NULL), '{}') AS codes
            FROM charity_market_data m
            LEFT JOIN charity_market_classifications c ON c.registered_number = m.registered_number
            WHERE m.classic
            GROUP BY m.registered_number, m.name""";

    private static final String MARK_NOT_CLASSIC =
            "UPDATE charity_market_data SET classic = false WHERE registered_number = ?";

    private static final String MARK_GRANT_MAKING_TRUST =
            "UPDATE charity_market_data SET grant_making_trust = true WHERE registered_number = ?";

    /**
     * One UPDATE (each row rewritten at most once): what_count counts What codes 101-117 (Who codes, 201+, are
     * stored too); local_only means at least one area and every area a local authority (the array parameter).
     * Only charities with codes or areas are touched; the rest keep the column defaults.
     */
    private static final String UPDATE_CODE_AND_AREA_COUNTS = """
            UPDATE charity_market_data m
            SET what_count = COALESCE(c.what_count, 0),
                local_authority_count = COALESCE(a.local_authorities, 0),
                local_only = COALESCE(a.local_authorities > 0 AND a.others = 0, false)
            FROM (SELECT registered_number FROM charity_market_classifications
                  UNION SELECT registered_number FROM charity_market_areas) touched
            LEFT JOIN (SELECT registered_number, count(*) FILTER (WHERE code BETWEEN 101 AND 117) AS what_count
                       FROM charity_market_classifications GROUP BY registered_number) c
              ON c.registered_number = touched.registered_number
            LEFT JOIN (SELECT registered_number,
                              count(*) FILTER (WHERE area_name = ANY (?)) AS local_authorities,
                              count(*) FILTER (WHERE NOT area_name = ANY (?)) AS others
                       FROM charity_market_areas GROUP BY registered_number) a
              ON a.registered_number = touched.registered_number
            WHERE m.registered_number = touched.registered_number""";

    /** Rewrites the table without the dead row versions the post-insert UPDATEs leave, and refreshes statistics. */
    private static final String COMPACT = "VACUUM (FULL, ANALYZE) charity_market_data";

    static final String SELECT_ROWS = """
            SELECT m.registered_number, m.name, m.income_band, m.latest_income, m.latest_expenditure,
                   m.income_change_pct, m.classic, m.in_good_standing, m.imported_at, m.date_of_registration,
                   m.files_on_time, m.has_key_policies, m.gift_aid,
                   (SELECT c.id FROM charities c WHERE c.charity_number = m.registered_number) AS charity_id
            FROM charity_market_data m""";

    static final RowMapper<MarketRow> MARKET_ROW = (rs, i) -> new MarketRow(
            rs.getLong("registered_number"), rs.getString("name"), rs.getString("income_band"),
            rs.getObject("latest_income", Long.class), rs.getObject("latest_expenditure", Long.class),
            rs.getBigDecimal("income_change_pct"), rs.getBoolean("classic"), rs.getBoolean("in_good_standing"),
            rs.getObject("charity_id", Long.class),
            rs.getTimestamp("imported_at").toInstant(), rs.getObject("date_of_registration", LocalDate.class),
            rs.getBoolean("files_on_time"), rs.getBoolean("has_key_policies"), rs.getBoolean("gift_aid"));

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    /** Same database, but reads results 1,000 rows at a time (a cursor, inside the import transaction). */
    private final JdbcTemplate streaming;

    public MarketDataStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.streaming = new JdbcTemplate(jdbc.getDataSource());
        this.streaming.setFetchSize(BATCH_SIZE);
    }

    public boolean isEmpty() {
        return !Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM charity_market_data)", Boolean.class));
    }

    /** When the current market data was imported; empty before the first import. */
    public Optional<Instant> lastImportedAt() {
        Timestamp latest = jdbc.queryForObject("SELECT max(imported_at) FROM charity_market_data", Timestamp.class);
        return Optional.ofNullable(latest).map(Timestamp::toInstant);
    }

    Optional<MarketRow> find(long registeredNumber) {
        return jdbc.query(SELECT_ROWS + " WHERE m.registered_number = ?", MARKET_ROW, registeredNumber)
                .stream().findFirst();
    }

    /** Charities matching the filter, in its order, up to its limit. Codes and areas are read separately. */
    List<MarketRow> search(MarketFilter filter) {
        StringBuilder sql = new StringBuilder(SELECT_ROWS).append(" WHERE TRUE");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (filter.classicOnly()) {
            sql.append(" AND m.classic");
        }
        if (filter.inGoodStandingOnly()) {
            sql.append(" AND m.in_good_standing");
        }
        if (filter.onAppOnly()) {
            sql.append(" AND EXISTS (SELECT 1 FROM charities c WHERE c.charity_number = m.registered_number)");
        }
        if (filter.minIncome() != null) {
            sql.append(" AND m.latest_income >= :minIncome");
            params.addValue("minIncome", filter.minIncome());
        }
        if (filter.maxIncome() != null) {
            sql.append(" AND m.latest_income <= :maxIncome");
            params.addValue("maxIncome", filter.maxIncome());
        }
        if (!filter.categories().isEmpty()) {
            sql.append(" AND EXISTS (SELECT 1 FROM charity_market_classifications k"
                    + " WHERE k.registered_number = m.registered_number AND k.code IN (:categoryCodes))");
            params.addValue("categoryCodes", filter.categories().stream()
                    .map(c -> Short.valueOf(c.getCode())).toList());
        }
        if (!filter.beneficiaries().isEmpty()) {
            sql.append(" AND EXISTS (SELECT 1 FROM charity_market_classifications k"
                    + " WHERE k.registered_number = m.registered_number AND k.code IN (:beneficiaryCodes))");
            params.addValue("beneficiaryCodes", filter.beneficiaries().stream()
                    .map(b -> Short.valueOf(b.getCode())).toList());
        }
        if (!filter.areas().isEmpty()) {
            sql.append(" AND EXISTS (SELECT 1 FROM charity_market_areas a"
                    + " WHERE a.registered_number = m.registered_number AND a.area_name IN (:areaNames))");
            params.addValue("areaNames", filter.areas().stream().map(OperatingArea::name).toList());
        }
        sql.append(switch (filter.sort()) {
            case NAME -> " ORDER BY m.name, m.registered_number";
            case INCOME -> " ORDER BY m.latest_income DESC NULLS LAST, m.name, m.registered_number";
            case INCOME_CHANGE -> " ORDER BY m.income_change_pct DESC NULLS LAST, m.name, m.registered_number";
        });
        sql.append(" LIMIT :limit");
        params.addValue("limit", filter.limit());
        return named.query(sql.toString(), params, MARKET_ROW);
    }

    /** Each charity's What and Who codes, lowest first. */
    Map<Long, List<Integer>> classificationCodes(Collection<Long> registeredNumbers) {
        Map<Long, List<Integer>> codes = new LinkedHashMap<>();
        if (!registeredNumbers.isEmpty()) {
            named.query("SELECT registered_number, code FROM charity_market_classifications"
                            + " WHERE registered_number IN (:numbers) ORDER BY registered_number, code",
                    Map.of("numbers", registeredNumbers),
                    rs -> {
                        codes.computeIfAbsent(rs.getLong(1), n -> new ArrayList<>()).add(rs.getInt(2));
                    });
        }
        return codes;
    }

    /** Each charity's area names, A-Z. */
    Map<Long, List<String>> areaNames(Collection<Long> registeredNumbers) {
        Map<Long, List<String>> areas = new LinkedHashMap<>();
        if (!registeredNumbers.isEmpty()) {
            named.query("SELECT registered_number, area_name FROM charity_market_areas"
                            + " WHERE registered_number IN (:numbers) ORDER BY registered_number, area_name",
                    Map.of("numbers", registeredNumbers),
                    rs -> {
                        areas.computeIfAbsent(rs.getLong(1), n -> new ArrayList<>()).add(rs.getString(2));
                    });
        }
        return areas;
    }

    /** TRUNCATE (unlike DELETE) frees the old rows' space straight away, so daily imports don't bloat the database. */
    void truncateAll() {
        jdbc.execute("TRUNCATE charity_market_areas, charity_market_classifications, charity_market_data");
    }

    int insertCharities(Iterator<CharityRecord> rows) {
        return insertAll(INSERT_CHARITY, rows, c -> new Object[]{
                c.registeredNumber(), c.name(), c.dateOfRegistration(), c.latestYearEnd(), c.latestIncome(),
                c.latestExpenditure(), c.previousIncome(), c.incomeChangePct(), c.incomeBand(), c.insolvent(),
                c.inAdministration(), c.reportingStatus(), c.classic(), c.inGoodStanding(),
                Timestamp.from(c.importedAt()), c.giftAid(), c.filesOnTime(), c.hasKeyPolicies()});
    }

    int insertClassifications(Iterator<ClassificationRecord> rows) {
        return insertAll(INSERT_CLASSIFICATION, rows, c -> new Object[]{c.registeredNumber(), (short) c.code()});
    }

    int insertAreas(Iterator<AreaRecord> rows) {
        return insertAll(INSERT_AREA, rows, a -> new Object[]{a.registeredNumber(), a.areaName()});
    }

    /** Sets grant_making_trust on these charities. Returns the number marked. */
    int markGrantMakingTrusts(Collection<Long> registeredNumbers) {
        List<Object[]> batch = new ArrayList<>(BATCH_SIZE);
        int marked = 0;
        for (Long number : registeredNumbers) {
            batch.add(new Object[]{number});
            if (batch.size() == BATCH_SIZE) {
                marked += update(MARK_GRANT_MAKING_TRUST, batch);
            }
        }
        return marked + update(MARK_GRANT_MAKING_TRUST, batch);
    }

    /**
     * Fills what_count, local_authority_count and local_only from the stored codes and areas, in SQL (nothing
     * held in memory). Run after both are inserted. Charities with no codes or areas keep the column defaults.
     */
    void updateCodeAndAreaCounts(Collection<String> localAuthorityNames) {
        String[] names = localAuthorityNames.toArray(String[]::new);
        jdbc.update(UPDATE_CODE_AND_AREA_COUNTS, ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("text", names));
            ps.setArray(2, ps.getConnection().createArrayOf("text", names));
        });
    }

    /**
     * VACUUM (FULL, ANALYZE) charity_market_data: removes the dead row versions every import leaves (classic
     * policy pass, grant-making trusts, code and area counts), so the table stays its real size, and refreshes
     * the planner's statistics for the index queries. Locks the table while it runs (about a second for the full
     * register). Must run outside a transaction, after the import has committed.
     */
    void compact() {
        jdbc.execute(COMPACT);
    }

    /**
     * Re-checks every classic charity with its stored classification codes and marks those that fail
     * {@code passes(name, codes)} as not classic. Streams the rows; holds at most one batch. Returns the number marked.
     */
    int markNotClassicUnless(BiPredicate<String, List<Integer>> passes) {
        List<Object[]> failed = new ArrayList<>(BATCH_SIZE);
        int[] marked = {0};
        streaming.query(CLASSIC_WITH_CODES, rs -> {
            Array array = rs.getArray("codes");
            List<Integer> codes = List.of((Integer[]) array.getArray());
            if (!passes.test(rs.getString("name"), codes)) {
                failed.add(new Object[]{rs.getLong("registered_number")});
                if (failed.size() == BATCH_SIZE) {
                    marked[0] += update(MARK_NOT_CLASSIC, failed);
                }
            }
        });
        return marked[0] + update(MARK_NOT_CLASSIC, failed);
    }

    private <T> int insertAll(String sql, Iterator<T> rows, Function<T, Object[]> toArgs) {
        int written = 0;
        List<Object[]> batch = new ArrayList<>(BATCH_SIZE);
        while (rows.hasNext()) {
            batch.add(toArgs.apply(rows.next()));
            if (batch.size() == BATCH_SIZE) {
                written += update(sql, batch);
            }
        }
        return written + update(sql, batch);
    }

    /** Runs and clears the batch; returns the rows changed (ON CONFLICT DO NOTHING rows count 0). */
    private int update(String sql, List<Object[]> batch) {
        if (batch.isEmpty()) {
            return 0;
        }
        int changed = 0;
        for (int count : jdbc.batchUpdate(sql, batch)) {
            changed += count == Statement.SUCCESS_NO_INFO ? 1 : Math.max(count, 0);
        }
        batch.clear();
        return changed;
    }
}
