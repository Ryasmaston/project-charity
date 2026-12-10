package com.example.project_charity.market;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Every number the market indices use, in ONE place: the index rules, the trust checks and the methodology API
 * all read them from here, so the published explanation can't disagree with the code. Defaults are spec 04's;
 * override any of them with market.index.* properties, e.g. market.index.hidden-gems.max-income=50000.
 * Money is in whole pounds; percentages are income change percentages.
 */
@Getter
@Setter
@Component
@ConfigurationProperties("market.index")
public class MarketIndexThresholds {

    /** Most charities one index returns (the API's limit is 1 to this). */
    private int maxResults = 50;

    /** "Active": latest accounts ended within this many months (and latest income above £0). */
    private int activeAccountsMonths = 24;

    /**
     * Applies to every index: leave out pass-through bodies, whose only beneficiary (Who) is "Other charities or
     * voluntary bodies". A charity with no Who codes isn't affected.
     */
    private boolean excludeOnlyOtherCharitiesBeneficiary = true;

    /**
     * Applies to every index: the charity must have at least one What category other than "General charitable
     * purposes" and "Other charitable purposes".
     */
    private boolean requireSpecificCategory = true;

    /** "Focused": this many What categories, inclusive. */
    private int focusedMinCategories = 1;
    private int focusedMaxCategories = 3;

    private final HiddenGems hiddenGems = new HiddenGems();
    private final SmallAndGrowing smallAndGrowing = new SmallAndGrowing();
    private final LocalHeroes localHeroes = new LocalHeroes();
    private final WellRun wellRun = new WellRun();
    private final Trust trust = new Trust();

    @Getter
    @Setter
    public static class HiddenGems {
        private long minIncome = 1_000;
        private long maxIncome = 100_000;
    }

    @Getter
    @Setter
    public static class SmallAndGrowing {
        private long minIncome = 10_000;
        private long maxIncome = 250_000;
        private long minPreviousIncome = 10_000;
        private BigDecimal minIncomeChangePct = new BigDecimal("10");
    }

    @Getter
    @Setter
    public static class LocalHeroes {
        private long minIncome = 1_000;
        private long maxIncome = 1_000_000;
        private int maxLocalAuthorities = 3;
    }

    @Getter
    @Setter
    public static class WellRun {
        /** Passes every trust check in use except at most this many. */
        private int maxFailedChecks = 1;
    }

    @Getter
    @Setter
    public static class Trust {
        /** The trust checks Well-Run and the checklists use (all six are available in the extract). */
        private List<TrustCheck> checksInUse = new ArrayList<>(Arrays.asList(TrustCheck.values()));
        /** Files on time: every annual return due in this many years arrived by its due date. */
        private int filesOnTimeYears = 3;
        /** Established: registered at least this many years ago. */
        private int establishedYears = 5;
        /** Stable income: income change not below this. */
        private BigDecimal stableIncomeMinChangePct = new BigDecimal("-25");
    }
}
