package com.example.project_charity.market;

import com.example.project_charity.market.TrustCheckEvaluator.TrustFacts;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrustCheckEvaluatorTest {

    // 23:30 UTC on 30 Jun 2026 is 00:30 on 1 Jul in London (BST), so this proves the London date is used
    private static final Clock SUMMER_NIGHT = Clock.fixed(Instant.parse("2026-06-30T23:30:00Z"), ZoneOffset.UTC);
    private static final Clock DEC_10 = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);

    private static final TrustFacts PASSES_ALL = new TrustFacts(true, true, LocalDate.of(2001, 1, 1), true,
            new BigDecimal("5.0"), true);

    private final MarketIndexThresholds thresholds = new MarketIndexThresholds();

    private TrustCheckEvaluator evaluator(Clock clock) {
        return new TrustCheckEvaluator(thresholds, clock);
    }

    private static boolean passed(List<TrustCheckResult> results, TrustCheck check) {
        return results.stream().filter(r -> r.check() == check).findFirst().orElseThrow().passed();
    }

    @Test
    void checklistHasEveryCheckInUseInOrder() {
        assertThat(evaluator(DEC_10).evaluate(PASSES_ALL)).containsExactly(
                new TrustCheckResult(TrustCheck.FILES_ON_TIME, true),
                new TrustCheckResult(TrustCheck.KEY_POLICIES, true),
                new TrustCheckResult(TrustCheck.ESTABLISHED, true),
                new TrustCheckResult(TrustCheck.GIFT_AID, true),
                new TrustCheckResult(TrustCheck.STABLE_INCOME, true),
                new TrustCheckResult(TrustCheck.IN_GOOD_STANDING, true));
    }

    @Test
    void storedFlagsFailTheirChecks() {
        List<TrustCheckResult> results = evaluator(DEC_10).evaluate(
                new TrustFacts(false, false, LocalDate.of(2001, 1, 1), false, new BigDecimal("5.0"), false));

        assertThat(passed(results, TrustCheck.FILES_ON_TIME)).isFalse();
        assertThat(passed(results, TrustCheck.KEY_POLICIES)).isFalse();
        assertThat(passed(results, TrustCheck.GIFT_AID)).isFalse();
        assertThat(passed(results, TrustCheck.IN_GOOD_STANDING)).isFalse();
    }

    @Test
    void establishedMeansRegisteredAtLeastFiveYearsAgo() {
        assertThat(passed(evaluator(DEC_10).evaluate(registered(LocalDate.of(2021, 12, 10))), TrustCheck.ESTABLISHED))
                .isTrue();
        assertThat(passed(evaluator(DEC_10).evaluate(registered(LocalDate.of(2021, 12, 11))), TrustCheck.ESTABLISHED))
                .isFalse();
        assertThat(passed(evaluator(DEC_10).evaluate(registered(null)), TrustCheck.ESTABLISHED)).isFalse();
    }

    @Test
    void establishedUsesTodayInLondon() {
        // 1 Jul 2026 in London: registered 1 Jul 2021 is exactly 5 years
        assertThat(passed(evaluator(SUMMER_NIGHT).evaluate(registered(LocalDate.of(2021, 7, 1))),
                TrustCheck.ESTABLISHED)).isTrue();
    }

    @Test
    void stableIncomeIsAChangeNotBelowMinus25WithUnknownAsNotPassed() {
        assertThat(passed(evaluator(DEC_10).evaluate(change("-25.0")), TrustCheck.STABLE_INCOME)).isTrue();
        assertThat(passed(evaluator(DEC_10).evaluate(change("-25.1")), TrustCheck.STABLE_INCOME)).isFalse();
        assertThat(passed(evaluator(DEC_10).evaluate(change(null)), TrustCheck.STABLE_INCOME)).isFalse();
    }

    @Test
    void onlyTheChecksInUseAreListed() {
        thresholds.getTrust().setChecksInUse(List.of(TrustCheck.GIFT_AID, TrustCheck.ESTABLISHED));

        assertThat(evaluator(DEC_10).evaluate(PASSES_ALL)).extracting(TrustCheckResult::check)
                .containsExactly(TrustCheck.ESTABLISHED, TrustCheck.GIFT_AID);
    }

    @Test
    void wellRunAllowsAtMostOneFailedCheck() {
        TrustCheckEvaluator evaluator = evaluator(DEC_10);
        List<TrustCheckResult> oneFailed = evaluator.evaluate(
                new TrustFacts(true, true, LocalDate.of(2001, 1, 1), false, new BigDecimal("5.0"), true));
        List<TrustCheckResult> twoFailed = evaluator.evaluate(
                new TrustFacts(true, false, LocalDate.of(2001, 1, 1), false, new BigDecimal("5.0"), true));

        assertThat(evaluator.isWellRun(evaluator.evaluate(PASSES_ALL))).isTrue();
        assertThat(evaluator.isWellRun(oneFailed)).isTrue();
        assertThat(evaluator.isWellRun(twoFailed)).isFalse();
    }

    @Test
    void wellRunIgnoresChecksNotInUse() {
        thresholds.getTrust().setChecksInUse(List.of(TrustCheck.FILES_ON_TIME, TrustCheck.IN_GOOD_STANDING,
                TrustCheck.ESTABLISHED));
        TrustCheckEvaluator evaluator = evaluator(DEC_10);

        // fails key policies, gift aid and stable income, none of which are in use
        assertThat(evaluator.isWellRun(evaluator.evaluate(
                new TrustFacts(true, false, LocalDate.of(2001, 1, 1), false, null, true)))).isTrue();
    }

    private static TrustFacts registered(LocalDate date) {
        return new TrustFacts(true, true, date, true, new BigDecimal("5.0"), true);
    }

    private static TrustFacts change(String pct) {
        return new TrustFacts(true, true, LocalDate.of(2001, 1, 1), true, pct == null ? null : new BigDecimal(pct),
                true);
    }
}
