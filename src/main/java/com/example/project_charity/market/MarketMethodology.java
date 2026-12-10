package com.example.project_charity.market;

import com.example.project_charity.market.MarketIndexThresholds.Trust;
import com.example.project_charity.model.CharityCategory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * "How we measure this": every index's rules and every trust check in use, in plain English, with the numbers
 * read from MarketIndexThresholds, the same object MarketIndexStore and TrustCheckEvaluator use. If a rule
 * changes there, change its sentence here.
 */
@Component
public class MarketMethodology {

    static final String DATA_SOURCE = "Charity Commission Register of Charities, Open Government Licence v3.0";

    static final List<String> CANT_MEASURE = List.of(
            "Impact: what difference a charity's work actually makes.",
            "Reviews or ratings from donors, beneficiaries or anyone else.",
            "Value for money: we don't rank or filter on spending ratios.",
            "Whether a charity follows the policies it says it has.",
            "Anything a charity hasn't told the Charity Commission.");

    static final List<String> THINGS_TO_KNOW = List.of(
            "Well-Run leans towards older, larger charities, because Gift Aid and Established favour them.",
            "Charities with no returns due yet don't pass Files on time.",
            "We never rank charities by how little they spend on running costs.");

    public record Methodology(String dataSource, Instant lastImportedAt, List<String> appliesToEveryIndex,
                              List<IndexRules> indices, List<TrustCheck> trustChecksInUse,
                              List<TrustCheckRule> trustChecks, List<String> cantMeasure,
                              List<String> thingsToKnow) {
    }

    public record IndexRules(String id, String name, String description, List<String> rules) {
    }

    public record TrustCheckRule(TrustCheck check, String name, String rule) {
    }

    private final MarketIndexThresholds thresholds;
    private final MarketIndexCatalog catalog;
    private final MarketDataStore store;

    public MarketMethodology(MarketIndexThresholds thresholds, MarketIndexCatalog catalog, MarketDataStore store) {
        this.thresholds = thresholds;
        this.catalog = catalog;
        this.store = store;
    }

    public Methodology methodology() {
        List<TrustCheck> inUse = Arrays.stream(TrustCheck.values())
                .filter(thresholds.getTrust().getChecksInUse()::contains)
                .toList();
        return new Methodology(DATA_SOURCE, store.lastImportedAt().orElse(null), appliesToEveryIndex(),
                catalog.all().stream().map(index -> new IndexRules(index.id(), index.name(), index.description(),
                        rules(index))).toList(),
                inUse,
                inUse.stream().map(check -> new TrustCheckRule(check, check.getLabel(), rule(check))).toList(),
                CANT_MEASURE, THINGS_TO_KNOW);
    }

    private List<String> appliesToEveryIndex() {
        List<String> rules = new ArrayList<>(List.of(
                "Classic charities only: not mainly a religious body, a private school, a university or an NHS body.",
                "In good standing: not insolvent, not in administration, and accounts not overdue or in double "
                        + "default.",
                "Active: latest income above £0 and latest accounts ended within the last "
                        + thresholds.getActiveAccountsMonths() + " months.",
                "Not a grant-making trust: we leave out charities that make grants to other organisations and "
                        + "whose name says Trust or Foundation.",
                "At most " + thresholds.getMaxResults() + " charities per index."));
        if (thresholds.isExcludeOnlyOtherCharitiesBeneficiary()) {
            rules.add("Not a pass-through body: we leave out a charity that only helps other charities or voluntary "
                    + "bodies.");
        }
        if (thresholds.isRequireSpecificCategory()) {
            rules.add("Says what it works on: at least one cause other than \"" + CharityCategory.GENERAL.getLabel()
                    + "\" and \"" + CharityCategory.OTHER.getLabel() + "\".");
        }
        return rules;
    }

    private List<String> rules(MarketIndex index) {
        String newOrderDaily = "A new order every day, the same for everyone.";
        return switch (index.kind()) {
            case HIDDEN_GEMS -> List.of(
                    "Income from " + range(thresholds.getHiddenGems().getMinIncome(),
                            thresholds.getHiddenGems().getMaxIncome()) + ".",
                    focused(),
                    newOrderDaily);
            case SMALL_AND_GROWING -> {
                MarketIndexThresholds.SmallAndGrowing rules = thresholds.getSmallAndGrowing();
                yield List.of(
                        "Income from " + range(rules.getMinIncome(), rules.getMaxIncome()) + ".",
                        "Previous year's income at least " + money(rules.getMinPreviousIncome()) + ".",
                        "Income grew by at least " + percent(rules.getMinIncomeChangePct()) + " on the year before.",
                        "Fastest growth first, then by name.");
            }
            case CAUSE -> List.of(
                    "Works on " + index.category().getLabel() + " (a Charity Commission \"What\" category).",
                    focused(),
                    "Largest income first.");
            case WELL_RUN -> List.of(
                    "Passes every trust check we use, or all but " + thresholds.getWellRun().getMaxFailedChecks()
                            + ".",
                    "Most checks passed first; then a new order every day, the same for everyone.");
            case FOR_YOU -> List.of(
                    "For user accounts with saved causes.",
                    "Works on at least one of your causes, and helps at least one of the groups of people you "
                            + "saved and works in at least one of your places, if you saved any.",
                    focused(),
                    "Most matches first; then a new order every day, so big charities don't always come first.");
            case LOCAL_HEROES -> {
                MarketIndexThresholds.LocalHeroes rules = thresholds.getLocalHeroes();
                yield List.of(
                        "For user accounts with saved areas.",
                        "Works in at least one of your saved areas.",
                        "Truly local: works in 1 to " + rules.getMaxLocalAuthorities()
                                + " local authorities and nowhere else (no regions such as \"Throughout England\", "
                                + "no countries).",
                        "Income from " + range(rules.getMinIncome(), rules.getMaxIncome()) + ".",
                        newOrderDaily);
            }
        };
    }

    private String rule(TrustCheck check) {
        Trust trust = thresholds.getTrust();
        return switch (check) {
            case FILES_ON_TIME -> "Every annual return due in the last " + trust.getFilesOnTimeYears()
                    + " years reached the Charity Commission by its due date. A charity with no return due in that "
                    + "time doesn't pass.";
            case KEY_POLICIES -> "Tells the Charity Commission it has both a safeguarding policy and a complaints "
                    + "policy.";
            case ESTABLISHED -> "Registered at least " + trust.getEstablishedYears() + " years ago.";
            case GIFT_AID -> "Registered with HMRC for Gift Aid.";
            case STABLE_INCOME -> "Income didn't fall by more than "
                    + percent(trust.getStableIncomeMinChangePct().negate())
                    + " on the year before. A charity without two recent years of income doesn't pass.";
            case IN_GOOD_STANDING -> "Not insolvent, not in administration, and accounts not overdue or in double "
                    + "default.";
        };
    }

    private String focused() {
        return "Focused: works on " + thresholds.getFocusedMinCategories() + " to "
                + thresholds.getFocusedMaxCategories() + " causes.";
    }

    private static String range(long min, long max) {
        return money(min) + " to " + money(max);
    }

    /** e.g. £1,000 */
    static String money(long pounds) {
        return "£" + NumberFormat.getIntegerInstance(Locale.UK).format(pounds);
    }

    /** e.g. 10%, 12.5% */
    static String percent(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString() + "%";
    }
}
