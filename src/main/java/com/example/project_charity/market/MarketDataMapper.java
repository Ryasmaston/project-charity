package com.example.project_charity.market;

import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import com.example.project_charity.service.ClassicCharityPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

/**
 * Pure market-data rules (no HTTP, no database): income change, income band, "in good standing" and "classic".
 */
@Component
public class MarketDataMapper {

    /** income_change_pct is NUMERIC(8,1): bigger changes (e.g. £1 to £5bn) are capped to fit. */
    static final BigDecimal MAX_INCOME_CHANGE = new BigDecimal("9999999.9");

    /** Accounts whose latest year ended longer ago than this don't get an income change. */
    static final int FRESH_ACCOUNTS_MONTHS = 24;

    private static final Set<String> NOT_IN_GOOD_STANDING_REPORTING =
            Set.of("Submission Overdue", "Submission Double Default");

    /** The policy checks the API's status code ("R"); every market charity is registered. */
    private static final String REGISTERED_CODE = "R";
    private static final int FIRST_WHO_CODE = 200;

    private static final long[] BAND_LIMITS =
            {5_000, 10_000, 25_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 5_000_000, 10_000_000};
    private static final String[] BANDS =
            {"0-5k", "5k-10k", "10k-25k", "25k-50k", "50k-100k", "100k-250k", "250k-500k", "500k-1m", "1m-5m",
                    "5m-10m"};
    private static final String TOP_BAND = "over-10m";

    /** One financial year's income from the annual return history. */
    public record YearIncome(LocalDate yearEnd, Long income) {}

    private final ClassicCharityPolicy policy;

    public MarketDataMapper(ClassicCharityPolicy policy) {
        this.policy = policy;
    }

    /**
     * Latest year's income against the previous year's, as a percentage to 1 decimal place.
     * Null if either year or income is missing, the previous income is 0, or the latest year ended
     * more than 24 months before today (stale accounts aren't current growth).
     */
    public static BigDecimal incomeChangePct(YearIncome latest, YearIncome previous, LocalDate today) {
        if (latest == null || previous == null || latest.income() == null || previous.income() == null
                || previous.income() == 0) {
            return null;
        }
        if (latest.yearEnd().isBefore(today.minusMonths(FRESH_ACCOUNTS_MONTHS))) {
            return null;
        }
        BigDecimal change = BigDecimal.valueOf(latest.income() - previous.income())
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous.income()), 1, RoundingMode.HALF_UP);
        return change.min(MAX_INCOME_CHANGE).max(MAX_INCOME_CHANGE.negate());
    }

    /** The Commission's income band, e.g. "10k-25k"; each band includes its upper limit. Null if no income. */
    public static String incomeBand(Long income) {
        if (income == null) {
            return null;
        }
        for (int i = 0; i < BAND_LIMITS.length; i++) {
            if (income <= BAND_LIMITS[i]) {
                return BANDS[i];
            }
        }
        return TOP_BAND;
    }

    /** Not insolvent, not in administration, and accounts not overdue or in double default. */
    public boolean isInGoodStanding(Boolean insolvent, Boolean inAdministration, String reportingStatus) {
        return !Boolean.TRUE.equals(insolvent)
                && !Boolean.TRUE.equals(inAdministration)
                // Set.of(...).contains(null) throws, and the extract can omit the status
                && (reportingStatus == null || !NOT_IN_GOOD_STANDING_REPORTING.contains(reportingStatus));
    }

    /** {@link ClassicCharityPolicy#mightBeGrantMakingTrust}: the name says Trust or Foundation. */
    public boolean mightBeGrantMakingTrust(String name) {
        return policy.mightBeGrantMakingTrust(CharityDetailsResponse.builder().name(name).build());
    }

    /**
     * "Classic": {@link ClassicCharityPolicy#passesDetailChecks}, given the charity's What (and any Who) codes.
     * Independent of good standing.
     */
    public boolean passesPolicy(String name, Collection<Integer> classificationCodes) {
        CharityDetailsResponse details = CharityDetailsResponse.builder()
                .name(name)
                .registrationStatus(REGISTERED_CODE)
                .classifications(classificationCodes.stream()
                        .filter(code -> code < FIRST_WHO_CODE)
                        .map(code -> new Classification("What", String.valueOf(code), null))
                        .toList())
                .build();
        return policy.passesDetailChecks(details);
    }
}
