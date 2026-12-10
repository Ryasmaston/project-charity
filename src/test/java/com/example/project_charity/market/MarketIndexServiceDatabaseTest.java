package com.example.project_charity.market;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.UserPreferences;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The index rules, run as SQL against the project-charity-test database (each test rolled back).
 * Today is Thursday 10 Dec 2026 in London. Every charity starts from a "passes everything" default
 * (see Seed) and each test changes only what it is testing.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({MarketDataStore.class, OperatingAreaCatalog.class})
class MarketIndexServiceDatabaseTest {

    static final Clock DEC_10 = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
    static final Clock DEC_11 = Clock.fixed(Instant.parse("2026-12-11T12:00:00Z"), ZoneOffset.UTC);
    static final Instant IMPORTED = Instant.parse("2026-12-10T04:30:00Z");

    static final int ANIMALS = 111;
    static final int ENVIRONMENT = 112;
    static final int HEALTH = 103;
    static final int DISABILITY = 104;
    static final int POVERTY = 105;
    static final int ELDERLY = 202;
    static final int CHILDREN = 201;
    static final int OTHER_CHARITIES = 205;
    static final int GENERAL = 101;
    static final int OTHER = 117;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MarketDataStore marketStore;

    @Autowired
    private OperatingAreaCatalog catalog;

    private MarketIndexThresholds thresholds;
    private long nextNumber;

    @BeforeEach
    void emptyMarket() {
        marketStore.truncateAll();
        thresholds = new MarketIndexThresholds();
        nextNumber = 8_000_001L;
    }

    // ---- helpers ----

    private MarketIndexService service(Clock clock) {
        TrustCheckEvaluator evaluator = new TrustCheckEvaluator(thresholds, clock);
        return new MarketIndexService(new MarketIndexCatalog(), new MarketIndexStore(jdbc, thresholds, clock),
                new MarketDataService(marketStore, catalog, evaluator));
    }

    private MarketIndexService service() {
        return service(DEC_10);
    }

    private List<Long> index(String id) {
        return numbers(service().getIndex(id, 50, Optional.empty()).orElseThrow());
    }

    private List<Long> forYou(UserPreferences prefs) {
        return numbers(service().getIndex("for-you", 50, Optional.of(prefs)).orElseThrow());
    }

    private List<Long> localHeroes(String... areas) {
        return numbers(service().getIndex("local-heroes", 50,
                Optional.of(new UserPreferences(Set.of(), Set.of(), Set.of(areas)))).orElseThrow());
    }

    private static List<Long> numbers(IndexResult result) {
        return result.charities().stream().map(CharityMarketSummary::registeredNumber).toList();
    }

    private static UserPreferences prefs(Set<CharityCategory> what, Set<CharityBeneficiary> who, Set<String> where) {
        return new UserPreferences(what, who, where);
    }

    /** A charity that passes every public index and every trust check, until a test changes it. */
    private final class Seed {
        final long number = nextNumber++;
        String name = "CHARITY " + number;
        Long income = 50_000L;
        Long previousIncome = 40_000L;
        String change = "25.0";
        LocalDate yearEnd = LocalDate.of(2026, 3, 31);
        LocalDate registered = LocalDate.of(2001, 1, 1);
        boolean classic = true;
        boolean inGoodStanding = true;
        boolean grantMakingTrust = false;
        boolean filesOnTime = true;
        boolean keyPolicies = true;
        boolean giftAid = true;
        List<Integer> codes = List.of(ANIMALS);
        List<String> areas = List.of("Leeds City");

        long insert() {
            jdbc.update("""
                    INSERT INTO charity_market_data (registered_number, name, date_of_registration, latest_year_end,
                      latest_income, previous_income, income_change_pct, classic, in_good_standing, imported_at,
                      grant_making_trust, files_on_time, has_key_policies, gift_aid)
                    VALUES (?, ?, ?, ?, ?, ?, CAST(? AS NUMERIC), ?, ?, ?, ?, ?, ?, ?)""",
                    number, name, registered, yearEnd, income, previousIncome, change, classic, inGoodStanding,
                    java.sql.Timestamp.from(IMPORTED), grantMakingTrust, filesOnTime, keyPolicies, giftAid);
            codes.forEach(code -> jdbc.update(
                    "INSERT INTO charity_market_classifications (registered_number, code) VALUES (?, ?)",
                    number, code.shortValue()));
            areas.forEach(area -> jdbc.update(
                    "INSERT INTO charity_market_areas (registered_number, area_name) VALUES (?, ?)", number, area));
            marketStore.updateCodeAndAreaCounts(
                    catalog.localAuthorities().stream().map(OperatingArea::name).toList());
            return number;
        }
    }

    private Seed charity() {
        return new Seed();
    }

    private long withIncome(long income) {
        Seed seed = charity();
        seed.income = income;
        return seed.insert();
    }

    private long withCodes(Integer... codes) {
        Seed seed = charity();
        seed.codes = List.of(codes);
        return seed.insert();
    }

    // ---- Applies to every index ----

    @Test
    void everyIndexNeedsIncomeAboveZero() {
        long active = withIncome(1_000);
        Seed none = charity();
        none.income = 0L;
        none.insert();
        Seed unknown = charity();
        unknown.income = null;
        unknown.insert();

        assertThat(index("hidden-gems")).containsExactly(active);
    }

    @Test
    void everyIndexNeedsAccountsEndedWithinTheLast24Months() {
        Seed fresh = charity();
        fresh.yearEnd = LocalDate.of(2024, 12, 10);
        long freshNumber = fresh.insert();
        Seed stale = charity();
        stale.yearEnd = LocalDate.of(2024, 12, 9);
        stale.insert();
        Seed none = charity();
        none.yearEnd = null;
        none.insert();

        assertThat(index("hidden-gems")).containsExactly(freshNumber);
    }

    @Test
    void everyIndexExcludesGrantMakingTrusts() {
        long kept = charity().insert();
        Seed trust = charity();
        trust.grantMakingTrust = true;
        trust.insert();

        assertThat(index("hidden-gems")).containsExactly(kept);
        assertThat(index("cause-animals")).containsExactly(kept);
    }

    @Test
    void everyIndexNeedsClassicCharities() {
        long kept = charity().insert();
        Seed unclassic = charity();
        unclassic.classic = false;
        unclassic.insert();

        assertThat(index("hidden-gems")).containsExactly(kept);
        assertThat(index("well-run")).containsExactly(kept);
    }

    @Test
    void everyIndexNeedsGoodStanding() {
        long kept = charity().insert();
        Seed overdue = charity();
        overdue.inGoodStanding = false;
        overdue.insert();

        assertThat(index("hidden-gems")).containsExactly(kept);
        assertThat(index("small-and-growing")).containsExactly(kept);
    }

    @Test
    void everyIndexExcludesCharitiesWhoseOnlyBeneficiaryIsOtherCharities() {
        withCodes(ANIMALS, OTHER_CHARITIES);
        long alsoChildren = withCodes(ANIMALS, OTHER_CHARITIES, CHILDREN);
        long noBeneficiaries = withCodes(ANIMALS);

        assertThat(index("hidden-gems")).containsExactlyInAnyOrder(alsoChildren, noBeneficiaries);
        assertThat(index("well-run")).containsExactlyInAnyOrder(alsoChildren, noBeneficiaries);
        assertThat(service().listIndices()).filteredOn(o -> o.id().equals("hidden-gems")).singleElement()
                .extracting(IndexOverview::charityCount).isEqualTo(2);
    }

    @Test
    void everyIndexNeedsAWhatCategoryOtherThanGeneralAndOther() {
        withCodes(GENERAL);
        withCodes(OTHER);
        withCodes(GENERAL, OTHER);
        withCodes(ELDERLY); // no What category at all
        long generalAndAnimals = withCodes(GENERAL, ANIMALS);
        long animals = withCodes(ANIMALS);

        // Well-Run has no focus rule, so only this rule keeps the uncategorised charity out
        assertThat(index("well-run")).containsExactlyInAnyOrder(generalAndAnimals, animals);
        assertThat(index("hidden-gems")).containsExactlyInAnyOrder(generalAndAnimals, animals);
    }

    @Test
    void bothCategoryRulesCanBeTurnedOff() {
        long passThrough = withCodes(ANIMALS, OTHER_CHARITIES);
        long generalOnly = withCodes(GENERAL);
        long uncategorised = withCodes(ELDERLY);

        thresholds.setExcludeOnlyOtherCharitiesBeneficiary(false);
        thresholds.setRequireSpecificCategory(false);

        assertThat(index("well-run")).containsExactlyInAnyOrder(passThrough, generalOnly, uncategorised);
    }

    // ---- Hidden Gems ----

    @Test
    void hiddenGemsIncomeIsFrom1000To100000Inclusive() {
        withIncome(999);
        long low = withIncome(1_000);
        long high = withIncome(100_000);
        withIncome(100_001);

        assertThat(index("hidden-gems")).containsExactlyInAnyOrder(low, high);
    }

    @Test
    void hiddenGemsAreFocusedOnOneToThreeCategories() {
        long one = withCodes(ANIMALS);
        long three = withCodes(ANIMALS, HEALTH, POVERTY);
        withCodes(ANIMALS, HEALTH, POVERTY, DISABILITY);
        withCodes(ELDERLY); // a Who code only: no What categories

        assertThat(index("hidden-gems")).containsExactlyInAnyOrder(one, three);
    }

    // ---- Daily rotation ----

    @Test
    void dailyRotationIsTheSameAllDayForEveryoneAndChangesTheNextDay() {
        IntStream.range(0, 12).forEach(i -> charity().insert());
        UserPreferences someone = prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Leeds City"));

        List<Long> morning = numbers(service(DEC_10).getIndex("hidden-gems", 50, Optional.empty()).orElseThrow());
        List<Long> evening = numbers(service(Clock.fixed(Instant.parse("2026-12-10T23:59:00Z"), ZoneOffset.UTC))
                .getIndex("hidden-gems", 50, Optional.of(someone)).orElseThrow());
        List<Long> tomorrow = numbers(service(DEC_11).getIndex("hidden-gems", 50, Optional.empty()).orElseThrow());

        assertThat(morning).hasSize(12);
        assertThat(evening).isEqualTo(morning);
        assertThat(tomorrow).containsExactlyInAnyOrderElementsOf(morning).isNotEqualTo(morning);
        assertThat(morning).as("not just registered-number order").isNotEqualTo(morning.stream().sorted().toList());
    }

    // ---- Small & Growing ----

    @Test
    void smallAndGrowingNeedsIncomeChangeOfAtLeastTenPercent() {
        Seed almost = charity();
        almost.change = "9.9";
        almost.insert();
        Seed enough = charity();
        enough.change = "10.0";
        long enoughNumber = enough.insert();
        Seed unknown = charity();
        unknown.change = null;
        unknown.insert();

        assertThat(index("small-and-growing")).containsExactly(enoughNumber);
    }

    @Test
    void smallAndGrowingNeedsPreviousIncomeOfAtLeast10000() {
        Seed small = charity();
        small.previousIncome = 9_999L;
        small.insert();
        Seed enough = charity();
        enough.previousIncome = 10_000L;
        long enoughNumber = enough.insert();

        assertThat(index("small-and-growing")).containsExactly(enoughNumber);
    }

    @Test
    void smallAndGrowingIncomeIsFrom10000To250000Inclusive() {
        withIncome(9_999);
        long low = withIncome(10_000);
        long high = withIncome(250_000);
        withIncome(250_001);

        assertThat(index("small-and-growing")).containsExactlyInAnyOrder(low, high);
    }

    @Test
    void smallAndGrowingIsOrderedByIncomeChangeThenName() {
        Seed slow = charity();
        slow.change = "12.0";
        long slowNumber = slow.insert();
        Seed fastB = charity();
        fastB.change = "80.0";
        fastB.name = "B FAST";
        long fastBNumber = fastB.insert();
        Seed fastA = charity();
        fastA.change = "80.0";
        fastA.name = "A FAST";
        long fastANumber = fastA.insert();

        assertThat(index("small-and-growing")).containsExactly(fastANumber, fastBNumber, slowNumber);
    }

    // ---- Cause indices ----

    @Test
    void causeIndicesExistForEveryCategoryExceptGeneralAndOther() {
        List<String> ids = service().listIndices().stream().map(IndexOverview::id).toList();

        assertThat(ids).contains("cause-animals", "cause-overseas-aid", "cause-human-rights")
                .doesNotContain("cause-general", "cause-other");
        assertThat(ids.stream().filter(id -> id.startsWith("cause-"))).hasSize(15);
    }

    @Test
    void causeIndexNeedsTheCategoryAndFocusOrderedByIncome() {
        long small = withIncome(5_000);
        long big = withIncome(900_000);
        withCodes(ENVIRONMENT);
        withCodes(ANIMALS, HEALTH, POVERTY, DISABILITY);

        assertThat(index("cause-animals")).containsExactly(big, small);
    }

    // ---- Well-Run ----

    @Test
    void wellRunAllowsAtMostOneFailedCheckAndListsMorePassedFirst() {
        Seed oneFailed = charity();
        oneFailed.giftAid = false;
        long oneFailedNumber = oneFailed.insert();
        long allPassed = charity().insert();
        Seed twoFailed = charity();
        twoFailed.giftAid = false;
        twoFailed.keyPolicies = false;
        twoFailed.insert();

        assertThat(index("well-run")).containsExactly(allPassed, oneFailedNumber);
    }

    @Test
    void wellRunUsesTheChecksComputedOnTheDay() {
        Seed young = charity();
        young.registered = LocalDate.of(2021, 12, 11); // not established: one failure
        long youngNumber = young.insert();
        Seed youngAndFalling = charity();
        youngAndFalling.registered = LocalDate.of(2021, 12, 11);
        youngAndFalling.change = "-25.1"; // and not stable: two failures
        youngAndFalling.insert();
        Seed fallingNoHistory = charity();
        fallingNoHistory.change = null; // unknown is not stable: one failure
        long fallingNumber = fallingNoHistory.insert();

        assertThat(index("well-run")).containsExactlyInAnyOrder(youngNumber, fallingNumber);
    }

    @Test
    void wellRunOnlyUsesTheChecksInUse() {
        Seed noGiftAidOrPolicies = charity();
        noGiftAidOrPolicies.giftAid = false;
        noGiftAidOrPolicies.keyPolicies = false;
        long number = noGiftAidOrPolicies.insert();
        assertThat(index("well-run")).isEmpty();

        thresholds.getTrust().setChecksInUse(List.of(TrustCheck.FILES_ON_TIME, TrustCheck.KEY_POLICIES,
                TrustCheck.ESTABLISHED, TrustCheck.STABLE_INCOME, TrustCheck.IN_GOOD_STANDING));

        IndexResult result = service().getIndex("well-run", 50, Optional.empty()).orElseThrow();
        assertThat(numbers(result)).containsExactly(number);
        assertThat(result.charities().getFirst().trustChecks()).extracting(TrustCheckResult::check)
                .doesNotContain(TrustCheck.GIFT_AID);
    }

    @Test
    void wellRunSqlAgreesWithTheChecklist() {
        IntStream.range(0, 30).forEach(i -> {
            Seed seed = charity();
            seed.giftAid = i % 2 == 0;
            seed.keyPolicies = i % 3 == 0;
            seed.filesOnTime = i % 5 != 0;
            seed.change = i % 7 == 0 ? "-40.0" : "5.0";
            seed.registered = i % 4 == 0 ? LocalDate.of(2024, 1, 1) : LocalDate.of(2001, 1, 1);
            seed.insert();
        });
        TrustCheckEvaluator evaluator = new TrustCheckEvaluator(thresholds, DEC_10);
        MarketDataService data = new MarketDataService(marketStore, catalog, evaluator);

        Set<Long> wellRun = Set.copyOf(index("well-run"));
        List<CharityMarketSummary> everyone = data.search(MarketFilter.builder().limit(200).build());

        assertThat(wellRun).isNotEmpty();
        everyone.forEach(c -> assertThat(wellRun.contains(c.registeredNumber()))
                .as("charity %d", c.registeredNumber()).isEqualTo(evaluator.isWellRun(c.trustChecks())));
    }

    // ---- For You ----

    @Test
    void forYouMatchesAnyOfTheUsersCategories() {
        long animals = withCodes(ANIMALS);
        long environment = withCodes(ENVIRONMENT);
        withCodes(HEALTH);

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of()))).containsExactly(animals);
        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT), Set.of(), Set.of())))
                .containsExactlyInAnyOrder(animals, environment);
    }

    @Test
    void forYouWithBeneficiariesNeedsOneOfThemToo() {
        long elderlyAnimals = withCodes(ANIMALS, ELDERLY);
        withCodes(ANIMALS);

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS), Set.of(CharityBeneficiary.ELDERLY), Set.of())))
                .containsExactly(elderlyAnimals);
    }

    @Test
    void forYouWithAreasNeedsOneOfThemToo() {
        Seed cardiff = charity();
        cardiff.areas = List.of("Cardiff");
        long cardiffNumber = cardiff.insert();
        charity().insert(); // Leeds

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Cardiff", "Barnet"))))
                .containsExactly(cardiffNumber);
    }

    @Test
    void forYouIsFocused() {
        withCodes(ANIMALS, HEALTH, POVERTY, DISABILITY);

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of()))).isEmpty();
    }

    @Test
    void forYouListsMoreMatchingPreferencesFirst() {
        Seed one = charity();
        one.income = 90_000L;
        long oneMatch = one.insert();
        Seed three = charity();
        three.income = 2_000L;
        three.codes = List.of(ANIMALS, ENVIRONMENT, HEALTH);
        long threeMatches = three.insert();
        Seed two = charity();
        two.codes = List.of(ANIMALS, ENVIRONMENT);
        long twoMatches = two.insert();

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT, CharityCategory.HEALTH),
                Set.of(), Set.of()))).containsExactly(threeMatches, twoMatches, oneMatch);
    }

    @Test
    void forYouCountsBeneficiaryAndAreaMatchesToo() {
        Seed categoryOnly = charity(); // animals, elderly, Leeds: 3 matches
        categoryOnly.codes = List.of(ANIMALS, ELDERLY);
        long threeMatches = categoryOnly.insert();
        Seed twoAreas = charity(); // animals, elderly, Leeds and Bradford: 4 matches
        twoAreas.codes = List.of(ANIMALS, ELDERLY);
        twoAreas.areas = List.of("Leeds City", "Bradford City");
        long fourMatches = twoAreas.insert();

        assertThat(forYou(prefs(Set.of(CharityCategory.ANIMALS), Set.of(CharityBeneficiary.ELDERLY),
                Set.of("Leeds City", "Bradford City")))).containsExactly(fourMatches, threeMatches);
    }

    @Test
    void forYouBreaksTiesByDailyRotationNotIncome() {
        // Same match count (one category); incomes rise with the registered number
        List<Long> byIncome = IntStream.range(0, 10).mapToObj(i -> withIncome(10_000L + i * 5_000L))
                .sorted(Comparator.reverseOrder()).toList();
        UserPreferences animals = prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of());

        List<Long> today = numbers(service(DEC_10).getIndex("for-you", 50, Optional.of(animals)).orElseThrow());
        List<Long> nextDay = numbers(service(DEC_11).getIndex("for-you", 50, Optional.of(animals)).orElseThrow());

        assertThat(today).containsExactlyInAnyOrderElementsOf(byIncome).isNotEqualTo(byIncome);
        assertThat(today).as("the same rotation as Hidden Gems")
                .isEqualTo(numbers(service(DEC_10).getIndex("hidden-gems", 50, Optional.empty()).orElseThrow()));
        assertThat(nextDay).isNotEqualTo(today);
    }

    @Test
    void forYouWithoutCategoriesNeedsPreferences() {
        charity().insert();

        IndexResult noCategories = service().getIndex("for-you", 50,
                Optional.of(prefs(Set.of(), Set.of(CharityBeneficiary.ELDERLY), Set.of("Leeds City")))).orElseThrow();
        IndexResult noUser = service().getIndex("for-you", 50, Optional.empty()).orElseThrow();

        assertThat(noCategories.needsPreferences()).isTrue();
        assertThat(noCategories.charities()).isEmpty();
        assertThat(noUser.needsPreferences()).isTrue();
        assertThat(noUser.charities()).isEmpty();
    }

    // ---- Local Heroes ----

    @Test
    void localHeroesWorkInOneOfTheUsersAreas() {
        long leeds = charity().insert();
        Seed cardiff = charity();
        cardiff.areas = List.of("Cardiff");
        long cardiffNumber = cardiff.insert();

        assertThat(localHeroes("Leeds City")).containsExactly(leeds);
        assertThat(localHeroes("Leeds City", "Cardiff")).containsExactlyInAnyOrder(leeds, cardiffNumber);
    }

    @Test
    void localHeroesExcludeRegionsAndCountries() {
        Seed region = charity();
        region.areas = List.of("Leeds City", "Throughout London");
        region.insert();
        Seed country = charity();
        country.areas = List.of("Leeds City", "Kenya");
        country.insert();
        long local = charity().insert();

        assertThat(localHeroes("Leeds City")).containsExactly(local);
    }

    @Test
    void localHeroesWorkInAtMostThreeLocalAuthorities() {
        Seed three = charity();
        three.areas = List.of("Leeds City", "Bradford City", "Cardiff");
        long threeNumber = three.insert();
        Seed four = charity();
        four.areas = List.of("Leeds City", "Bradford City", "Cardiff", "Barnet");
        four.insert();

        assertThat(localHeroes("Leeds City")).containsExactly(threeNumber);
    }

    @Test
    void localHeroesIncomeIsFrom1000To1000000Inclusive() {
        withIncome(999);
        long low = withIncome(1_000);
        long high = withIncome(1_000_000);
        withIncome(1_000_001);

        assertThat(localHeroes("Leeds City")).containsExactlyInAnyOrder(low, high);
    }

    @Test
    void localHeroesWithoutAreasNeedsPreferences() {
        charity().insert();

        IndexResult result = service().getIndex("local-heroes", 50,
                Optional.of(prefs(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of()))).orElseThrow();

        assertThat(result.needsPreferences()).isTrue();
        assertThat(result.charities()).isEmpty();
    }

    // ---- The service ----

    @Test
    void listIndicesCountsEveryMatchButExcludesPersonalIndices() {
        IntStream.range(0, 55).forEach(i -> charity().insert());
        withIncome(500_000); // too big for Hidden Gems

        List<IndexOverview> overviews = service().listIndices();

        assertThat(overviews).extracting(IndexOverview::id).startsWith("hidden-gems", "small-and-growing")
                .contains("well-run").doesNotContain("for-you", "local-heroes");
        assertThat(overviews).filteredOn(o -> o.id().equals("hidden-gems")).singleElement()
                .satisfies(o -> {
                    assertThat(o.charityCount()).isEqualTo(55);
                    assertThat(o.name()).isEqualTo("Hidden Gems");
                    assertThat(o.description()).isNotBlank();
                });
        assertThat(overviews).filteredOn(o -> o.id().equals("cause-animals")).singleElement()
                .extracting(IndexOverview::charityCount).isEqualTo(56);
    }

    @Test
    void getIndexReturnsAtMostTheLimitWithTrustChecklists() {
        IntStream.range(0, 55).forEach(i -> charity().insert());

        IndexResult result = service().getIndex("hidden-gems", 50, Optional.empty()).orElseThrow();

        assertThat(result.id()).isEqualTo("hidden-gems");
        assertThat(result.personal()).isFalse();
        assertThat(result.needsPreferences()).isFalse();
        assertThat(result.charities()).hasSize(50);
        assertThat(result.charities().getFirst().trustChecks()).hasSize(6).allMatch(TrustCheckResult::passed);
        assertThat(service().getIndex("hidden-gems", 5, Optional.empty()).orElseThrow().charities()).hasSize(5);
    }

    @Test
    void unknownIndexIsEmpty() {
        assertThat(service().getIndex("penny-stocks", 50, Optional.empty())).isEmpty();
    }

    @Test
    void trustChecksForASummaryAreItsChecklist() {
        Seed noGiftAid = charity();
        noGiftAid.giftAid = false;
        noGiftAid.insert();
        CharityMarketSummary summary = service().getIndex("well-run", 50, Optional.empty()).orElseThrow()
                .charities().getFirst();

        assertThat(service().trustChecks(summary))
                .contains(new TrustCheckResult(TrustCheck.GIFT_AID, false),
                        new TrustCheckResult(TrustCheck.FILES_ON_TIME, true));
    }
}
