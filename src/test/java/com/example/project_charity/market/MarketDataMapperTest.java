package com.example.project_charity.market;

import com.example.project_charity.market.MarketDataMapper.YearIncome;
import com.example.project_charity.service.ClassicCharityPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MarketDataMapperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    private final MarketDataMapper mapper = new MarketDataMapper(new ClassicCharityPolicy());

    // --- income change ---

    private static YearIncome year(String end, Long income) {
        return new YearIncome(LocalDate.parse(end), income);
    }

    @Test
    void incomeChangeIsPercentageRoundedToOneDecimalPlace() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 115_000L), year("2025-03-31", 100_000L), TODAY))
                .isEqualByComparingTo("15.0");
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 2L), year("2025-03-31", 3L), TODAY))
                .isEqualByComparingTo("-33.3");
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 100_050L), year("2025-03-31", 100_000L), TODAY))
                .isEqualByComparingTo("0.1");
    }

    @Test
    void incomeChangeCanBeNegative() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 40_000L), year("2025-03-31", 50_000L), TODAY))
                .isEqualByComparingTo("-20.0");
    }

    @Test
    void incomeChangeIsNullWhenAYearIsMissing() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 40_000L), null, TODAY)).isNull();
        assertThat(MarketDataMapper.incomeChangePct(null, null, TODAY)).isNull();
    }

    @Test
    void incomeChangeIsNullWhenAnIncomeIsMissing() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", null), year("2025-03-31", 50_000L), TODAY)).isNull();
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 40_000L), year("2025-03-31", null), TODAY)).isNull();
    }

    @Test
    void incomeChangeIsNullWhenPreviousIncomeIsZero() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 40_000L), year("2025-03-31", 0L), TODAY)).isNull();
    }

    @Test
    void incomeChangeIsNullWhenLatestYearEndedMoreThan24MonthsAgo() {
        assertThat(MarketDataMapper.incomeChangePct(year("2024-12-09", 40_000L), year("2023-12-09", 20_000L), TODAY)).isNull();
        assertThat(MarketDataMapper.incomeChangePct(year("2019-03-31", 40_000L), year("2018-03-31", 20_000L), TODAY)).isNull();
    }

    @Test
    void incomeChangeCountsWhenLatestYearEndedExactly24MonthsAgo() {
        assertThat(MarketDataMapper.incomeChangePct(year("2024-12-10", 40_000L), year("2023-12-10", 20_000L), TODAY))
                .isEqualByComparingTo("100.0");
    }

    @Test
    void hugeIncomeChangeIsCappedToFitTheColumn() {
        assertThat(MarketDataMapper.incomeChangePct(year("2026-03-31", 5_000_000_000L), year("2025-03-31", 1L), TODAY))
                .isEqualByComparingTo(MarketDataMapper.MAX_INCOME_CHANGE);
        assertThat(MarketDataMapper.MAX_INCOME_CHANGE).isEqualByComparingTo(new BigDecimal("9999999.9"));
    }

    // --- income bands ---

    @ParameterizedTest
    @CsvSource({
            "0, 0-5k", "5000, 0-5k",
            "5001, 5k-10k", "10000, 5k-10k",
            "10001, 10k-25k", "25000, 10k-25k",
            "25001, 25k-50k", "50000, 25k-50k",
            "50001, 50k-100k", "100000, 50k-100k",
            "100001, 100k-250k", "250000, 100k-250k",
            "250001, 250k-500k", "500000, 250k-500k",
            "500001, 500k-1m", "1000000, 500k-1m",
            "1000001, 1m-5m", "5000000, 1m-5m",
            "5000001, 5m-10m", "10000000, 5m-10m",
            "10000001, over-10m", "339366904, over-10m"
    })
    void incomeBandsAtEveryBoundary(long income, String band) {
        assertThat(MarketDataMapper.incomeBand(income)).isEqualTo(band);
    }

    @Test
    void noIncomeMeansNoBand() {
        assertThat(MarketDataMapper.incomeBand(null)).isNull();
    }

    // --- in good standing: not insolvent, not in administration, accounts not overdue / double default ---

    @Test
    void charityWithReportsInIsInGoodStanding() {
        assertThat(mapper.isInGoodStanding(false, false, "Submission Received")).isTrue();
        assertThat(mapper.isInGoodStanding(false, false, "Submission Received Late")).isTrue();
        assertThat(mapper.isInGoodStanding(null, null, "New")).isTrue();
        assertThat(mapper.isInGoodStanding(false, false, null)).isTrue();
    }

    @Test
    void insolventCharityIsNotInGoodStanding() {
        assertThat(mapper.isInGoodStanding(true, false, "Submission Received")).isFalse();
    }

    @Test
    void charityInAdministrationIsNotInGoodStanding() {
        assertThat(mapper.isInGoodStanding(false, true, "Submission Received")).isFalse();
    }

    @Test
    void overdueCharityIsNotInGoodStanding() {
        assertThat(mapper.isInGoodStanding(false, false, "Submission Overdue")).isFalse();
    }

    @Test
    void doubleDefaultCharityIsNotInGoodStanding() {
        assertThat(mapper.isInGoodStanding(false, false, "Submission Double Default")).isFalse();
    }

    // --- classic: passes ClassicCharityPolicy ---

    @Test
    void ordinaryCharityIsClassic() {
        assertThat(mapper.passesPolicy("SAVE THE BEES", List.of(111, 112))).isTrue();
        assertThat(mapper.passesPolicy("NEW CHARITY", List.of())).isTrue();
    }

    @Test
    void religiousOnlyCharityIsNotClassic() {
        assertThat(mapper.passesPolicy("ST MARY'S PARISH", List.of(108))).isFalse();
    }

    @Test
    void privateSchoolIsNotClassic() {
        assertThat(mapper.passesPolicy("ST BEDE'S PREP SCHOOL", List.of(102))).isFalse();
    }

    @Test
    void nhsOrHospitalNameIsNotClassic() {
        assertThat(mapper.passesPolicy("LEEDS HOSPITAL CHARITY", List.of(103))).isFalse();
    }

    @Test
    void policyCheckUsesOnlyWhatCodes() {
        // 201 is a Who code: with it, the What codes are still just {108}, so still mainly religious
        assertThat(mapper.passesPolicy("ST MARY'S PARISH", List.of(108, 201))).isFalse();
        assertThat(mapper.passesPolicy("ST MARY'S PARISH", List.of(108, 105))).isTrue();
    }

    @Test
    void classicAndGoodStandingAreIndependent() {
        // overdue accounts don't stop a charity being classic, and a parish can be in good standing
        assertThat(mapper.passesPolicy("SAVE THE BEES", List.of(111))).isTrue();
        assertThat(mapper.isInGoodStanding(false, false, "Submission Double Default")).isFalse();
        assertThat(mapper.passesPolicy("ST MARY'S PARISH", List.of(108))).isFalse();
        assertThat(mapper.isInGoodStanding(false, false, "Submission Received")).isTrue();
    }
}
