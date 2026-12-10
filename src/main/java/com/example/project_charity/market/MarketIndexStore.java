package com.example.project_charity.market;

import com.example.project_charity.market.MarketDataStore.MarketRow;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.service.UserPreferences;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The index rules as SQL over charity_market_data. Every number comes from MarketIndexThresholds; "today" is
 * the London date from the Clock. The rules match MarketMethodology's plain-English text and, for Well-Run,
 * TrustCheckEvaluator.
 */
@Repository
public class MarketIndexStore {

    /**
     * Daily rotation: a hash of the registered number and today's date. The same order for everyone all day,
     * a new order every day, nothing stored. The registered number breaks (very unlikely) ties.
     */
    static final String DAILY_ROTATION = "md5(m.registered_number::text || :rotationDay), m.registered_number";

    private final NamedParameterJdbcTemplate named;
    private final MarketIndexThresholds thresholds;
    private final Clock clock;

    public MarketIndexStore(JdbcTemplate jdbc, MarketIndexThresholds thresholds, Clock clock) {
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.thresholds = thresholds;
        this.clock = clock;
    }

    /** The index's charities in its order, at most limit. A personal index needs the prefs it's built from. */
    List<MarketRow> find(MarketIndex index, UserPreferences prefs, int limit) {
        Query query = query(index, prefs);
        query.params().addValue("limit", limit);
        return named.query(MarketDataStore.SELECT_ROWS + " WHERE " + query.where() + " ORDER BY " + query.orderBy()
                + " LIMIT :limit", query.params(), MarketDataStore.MARKET_ROW);
    }

    /** The most charities one index returns. */
    int maxResults() {
        return thresholds.getMaxResults();
    }

    /** How many charities match a public index today. */
    int count(MarketIndex index) {
        Query query = query(index, UserPreferences.none());
        Integer count = named.queryForObject("SELECT count(*) FROM charity_market_data m WHERE " + query.where(),
                query.params(), Integer.class);
        return count == null ? 0 : count;
    }

    private record Query(String where, String orderBy, MapSqlParameterSource params) {
    }

    private Query query(MarketIndex index, UserPreferences prefs) {
        if (index.needsPreferences(prefs)) {
            throw new IllegalArgumentException(index.id() + " needs the user's saved preferences");
        }
        LocalDate today = TrustCheckEvaluator.londonToday(clock);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("rotationDay", today.toString())
                .addValue("accountsSince", today.minusMonths(thresholds.getActiveAccountsMonths()))
                .addValue("focusedMin", thresholds.getFocusedMinCategories())
                .addValue("focusedMax", thresholds.getFocusedMaxCategories());
        List<String> where = new ArrayList<>(List.of(
                // Applies to every index: classic, in good standing, active, not a grant-making trust
                "m.classic", "m.in_good_standing", "m.latest_income > 0", "m.latest_year_end >= :accountsSince",
                "NOT m.grant_making_trust"));
        if (thresholds.isExcludeOnlyOtherCharitiesBeneficiary()) {
            // Not a pass-through body: has Who "other charities", and no other Who code
            where.add("NOT (" + hasAnyCode("otherCharitiesCode") + " AND NOT " + hasAnyCode("otherWhoCodes") + ")");
            params.addValue("otherCharitiesCode", List.of(Short.valueOf(CharityBeneficiary.OTHER_CHARITIES.getCode())))
                    .addValue("otherWhoCodes", codes(Arrays.stream(CharityBeneficiary.values())
                            .filter(b -> b != CharityBeneficiary.OTHER_CHARITIES).map(CharityBeneficiary::getCode)));
        }
        if (thresholds.isRequireSpecificCategory()) {
            where.add(hasAnyCode("specificCategoryCodes"));
            params.addValue("specificCategoryCodes", codes(Arrays.stream(CharityCategory.values())
                    .filter(c -> c != CharityCategory.GENERAL && c != CharityCategory.OTHER)
                    .map(CharityCategory::getCode)));
        }
        String focused = "m.what_count BETWEEN :focusedMin AND :focusedMax";

        String orderBy = switch (index.kind()) {
            case HIDDEN_GEMS -> {
                MarketIndexThresholds.HiddenGems rules = thresholds.getHiddenGems();
                where.add("m.latest_income BETWEEN :minIncome AND :maxIncome");
                where.add(focused);
                params.addValue("minIncome", rules.getMinIncome()).addValue("maxIncome", rules.getMaxIncome());
                yield DAILY_ROTATION;
            }
            case SMALL_AND_GROWING -> {
                MarketIndexThresholds.SmallAndGrowing rules = thresholds.getSmallAndGrowing();
                where.add("m.latest_income BETWEEN :minIncome AND :maxIncome");
                where.add("m.previous_income >= :minPreviousIncome");
                where.add("m.income_change_pct >= :minIncomeChange");
                params.addValue("minIncome", rules.getMinIncome()).addValue("maxIncome", rules.getMaxIncome())
                        .addValue("minPreviousIncome", rules.getMinPreviousIncome())
                        .addValue("minIncomeChange", rules.getMinIncomeChangePct());
                yield "m.income_change_pct DESC, m.name, m.registered_number";
            }
            case CAUSE -> {
                where.add(focused);
                where.add(hasAnyCode("causeCode"));
                params.addValue("causeCode", List.of(code(index.category())));
                yield "m.latest_income DESC, m.name, m.registered_number";
            }
            case WELL_RUN -> {
                String passed = checksPassed(params, today);
                int inUse = thresholds.getTrust().getChecksInUse().size();
                where.add(passed + " >= :minChecksPassed");
                params.addValue("minChecksPassed", inUse - thresholds.getWellRun().getMaxFailedChecks());
                yield passed + " DESC, " + DAILY_ROTATION;
            }
            case FOR_YOU -> {
                where.add(focused);
                where.add(hasAnyCode("whatCodes"));
                params.addValue("whatCodes", codes(prefs.what().stream().map(CharityCategory::getCode)));
                List<Short> matchCodes = codes(Stream.concat(prefs.what().stream().map(CharityCategory::getCode),
                        prefs.who().stream().map(CharityBeneficiary::getCode)));
                params.addValue("matchCodes", matchCodes);
                String matches = "(SELECT count(*) FROM charity_market_classifications k"
                        + " WHERE k.registered_number = m.registered_number AND k.code IN (:matchCodes))";
                if (!prefs.who().isEmpty()) {
                    where.add(hasAnyCode("whoCodes"));
                    params.addValue("whoCodes", codes(prefs.who().stream().map(CharityBeneficiary::getCode)));
                }
                if (!prefs.where().isEmpty()) {
                    where.add(worksInAny());
                    params.addValue("areaNames", List.copyOf(prefs.where()));
                    matches += " + (SELECT count(*) FROM charity_market_areas a"
                            + " WHERE a.registered_number = m.registered_number AND a.area_name IN (:areaNames))";
                }
                // Ties go to the daily rotation, not income, so big charities don't always come first
                yield "(" + matches + ") DESC, " + DAILY_ROTATION;
            }
            case LOCAL_HEROES -> {
                MarketIndexThresholds.LocalHeroes rules = thresholds.getLocalHeroes();
                where.add("m.local_only");
                where.add("m.local_authority_count BETWEEN 1 AND :maxLocalAuthorities");
                where.add("m.latest_income BETWEEN :minIncome AND :maxIncome");
                where.add(worksInAny());
                params.addValue("maxLocalAuthorities", rules.getMaxLocalAuthorities())
                        .addValue("minIncome", rules.getMinIncome()).addValue("maxIncome", rules.getMaxIncome())
                        .addValue("areaNames", List.copyOf(prefs.where()));
                yield DAILY_ROTATION;
            }
        };
        return new Query(String.join(" AND ", where), orderBy, params);
    }

    /** The number of trust checks in use that the charity passes (TrustCheckEvaluator's rules, in SQL). */
    private String checksPassed(MapSqlParameterSource params, LocalDate today) {
        MarketIndexThresholds.Trust trust = thresholds.getTrust();
        params.addValue("establishedBy", today.minusYears(trust.getEstablishedYears()))
                .addValue("stableMin", trust.getStableIncomeMinChangePct());
        String sum = Arrays.stream(TrustCheck.values())
                .filter(trust.getChecksInUse()::contains)
                .map(check -> "CASE WHEN " + switch (check) {
                    case FILES_ON_TIME -> "m.files_on_time";
                    case KEY_POLICIES -> "m.has_key_policies";
                    case ESTABLISHED -> "m.date_of_registration <= :establishedBy";
                    case GIFT_AID -> "m.gift_aid";
                    case STABLE_INCOME -> "m.income_change_pct >= :stableMin";
                    case IN_GOOD_STANDING -> "m.in_good_standing";
                } + " THEN 1 ELSE 0 END")
                .collect(Collectors.joining(" + "));
        return sum.isEmpty() ? "0" : "(" + sum + ")";
    }

    private static String hasAnyCode(String param) {
        return "EXISTS (SELECT 1 FROM charity_market_classifications k"
                + " WHERE k.registered_number = m.registered_number AND k.code IN (:" + param + "))";
    }

    private static String worksInAny() {
        return "EXISTS (SELECT 1 FROM charity_market_areas a"
                + " WHERE a.registered_number = m.registered_number AND a.area_name IN (:areaNames))";
    }

    private static Short code(CharityCategory category) {
        return Short.valueOf(category.getCode());
    }

    private static List<Short> codes(Stream<String> codes) {
        return codes.map(Short::valueOf).toList();
    }
}
