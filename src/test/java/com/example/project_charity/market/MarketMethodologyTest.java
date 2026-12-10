package com.example.project_charity.market;

import com.example.project_charity.market.MarketMethodology.IndexRules;
import com.example.project_charity.market.MarketMethodology.Methodology;
import com.example.project_charity.market.MarketMethodology.TrustCheckRule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MarketMethodologyTest {

    private final MarketIndexThresholds thresholds = new MarketIndexThresholds();
    private final MarketDataStore store = mock(MarketDataStore.class);

    private Methodology methodology() {
        return new MarketMethodology(thresholds, new MarketIndexCatalog(), store).methodology();
    }

    private static List<String> rules(Methodology methodology, String id) {
        return methodology.indices().stream().filter(i -> i.id().equals(id)).findFirst()
                .map(IndexRules::rules).orElseThrow();
    }

    @Test
    void namesTheDataSourceAndTheLastImport() {
        when(store.lastImportedAt()).thenReturn(Optional.of(Instant.parse("2026-12-10T04:30:00Z")));

        Methodology methodology = methodology();

        assertThat(methodology.dataSource())
                .isEqualTo("Charity Commission Register of Charities, Open Government Licence v3.0");
        assertThat(methodology.lastImportedAt()).isEqualTo(Instant.parse("2026-12-10T04:30:00Z"));
    }

    @Test
    void lastImportIsNullBeforeTheFirstImport() {
        when(store.lastImportedAt()).thenReturn(Optional.empty());

        assertThat(methodology().lastImportedAt()).isNull();
    }

    @Test
    void rulesForEveryIndexUseTheThresholdNumbers() {
        Methodology methodology = methodology();

        assertThat(methodology.appliesToEveryIndex()).anyMatch(r -> r.contains("£0") && r.contains("24 months"))
                .anyMatch(r -> r.contains("Trust or Foundation"))
                .anyMatch(r -> r.contains("50 charities"));
        assertThat(rules(methodology, "hidden-gems")).anyMatch(r -> r.contains("£1,000 to £100,000"))
                .anyMatch(r -> r.contains("1 to 3"));
        assertThat(rules(methodology, "small-and-growing")).anyMatch(r -> r.contains("£10,000 to £250,000"))
                .anyMatch(r -> r.contains("at least £10,000"))
                .anyMatch(r -> r.contains("at least 10%"));
        assertThat(rules(methodology, "cause-animals")).anyMatch(r -> r.contains("Animals"));
        assertThat(rules(methodology, "well-run")).anyMatch(r -> r.contains("all but 1"));
        assertThat(rules(methodology, "for-you")).anyMatch(r -> r.contains("Most matches first"));
        assertThat(rules(methodology, "local-heroes")).anyMatch(r -> r.contains("1 to 3 local authorities"))
                .anyMatch(r -> r.contains("£1,000 to £1,000,000"));
    }

    @Test
    void theCategoryRulesAreListedUnderEveryIndexOnlyWhenOn() {
        assertThat(methodology().appliesToEveryIndex())
                .anyMatch(r -> r.contains("only helps other charities"))
                .anyMatch(r -> r.contains("General charitable purposes") && r.contains("Other charitable purposes"));

        thresholds.setExcludeOnlyOtherCharitiesBeneficiary(false);
        thresholds.setRequireSpecificCategory(false);

        assertThat(methodology().appliesToEveryIndex())
                .noneMatch(r -> r.contains("only helps other charities"))
                .noneMatch(r -> r.contains("General charitable purposes"));
    }

    @Test
    void everyIndexHasRules() {
        assertThat(methodology().indices()).extracting(IndexRules::id)
                .containsExactlyElementsOf(new MarketIndexCatalog().all().stream().map(MarketIndex::id).toList());
        assertThat(methodology().indices()).allMatch(i -> !i.rules().isEmpty());
    }

    @Test
    void trustChecksAreExactlyTheOnesInUseWithTheirNumbers() {
        thresholds.getTrust().setChecksInUse(List.of(TrustCheck.STABLE_INCOME, TrustCheck.FILES_ON_TIME,
                TrustCheck.ESTABLISHED));
        thresholds.getTrust().setStableIncomeMinChangePct(new BigDecimal("-30"));

        Methodology methodology = methodology();

        assertThat(methodology.trustChecksInUse())
                .containsExactly(TrustCheck.FILES_ON_TIME, TrustCheck.ESTABLISHED, TrustCheck.STABLE_INCOME);
        assertThat(methodology.trustChecks()).extracting(TrustCheckRule::check)
                .containsExactlyElementsOf(methodology.trustChecksInUse());
        assertThat(methodology.trustChecks()).extracting(TrustCheckRule::rule)
                .anyMatch(r -> r.contains("last 3 years"))
                .anyMatch(r -> r.contains("at least 5 years ago"))
                .anyMatch(r -> r.contains("more than 30%"));
    }

    @Test
    void saysWhatWeCantMeasure() {
        assertThat(methodology().cantMeasure()).anyMatch(s -> s.toLowerCase().contains("impact"))
                .anyMatch(s -> s.toLowerCase().contains("reviews"));
    }

    @Test
    void listsThingsToKnow() {
        assertThat(methodology().thingsToKnow()).containsExactly(
                "Well-Run leans towards older, larger charities, because Gift Aid and Established favour them.",
                "Charities with no returns due yet don't pass Files on time.",
                "We never rank charities by how little they spend on running costs.");
    }
}
