package com.example.project_charity.market;

import com.example.project_charity.config.ClockConfig;
import com.example.project_charity.market.MarketDataStore.AreaRecord;
import com.example.project_charity.market.MarketDataStore.CharityRecord;
import com.example.project_charity.market.MarketDataStore.ClassificationRecord;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.OperatingArea.Kind;
import com.example.project_charity.repository.CharityLogoRepository;
import com.example.project_charity.service.OperatingAreaCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// Runs on the project-charity-test database; each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({MarketDataService.class, MarketDataStore.class, OperatingAreaCatalog.class, TrustCheckEvaluator.class,
        MarketIndexThresholds.class, ClockConfig.class})
class MarketDataServiceDatabaseTest {

    static final Instant IMPORTED = Instant.parse("2026-12-10T04:30:00Z");

    static final long ALPHA = 9_000_001L;
    static final long BRAVO = 9_000_002L;
    static final long CHURCH = 9_000_003L;
    static final long DELTA = 9_000_004L;
    static final long ECHO = 9_000_005L;
    static final long FOXTROT = 9_000_006L;

    static final OperatingArea LEEDS = new OperatingArea("Leeds City", Kind.LOCAL_AUTHORITY, "England");
    static final OperatingArea LONDON = new OperatingArea("Throughout London", Kind.REGION, null);
    static final OperatingArea KENYA = new OperatingArea("Kenya", Kind.COUNTRY, "Africa");
    static final OperatingArea CARDIFF = new OperatingArea("Cardiff", Kind.LOCAL_AUTHORITY, "Wales");

    @Autowired
    private MarketDataService service;

    @Autowired
    private MarketDataStore store;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private CharityLogoRepository charityLogoRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** DELTA DOGS's row in charities */
    private Charity deltaWithCharitiesRow;

    @BeforeEach
    void seed() {
        store.truncateAll();
        store.insertCharities(List.of(
                charity(ALPHA, "ALPHA ANIMALS", 50_000L, "10.0", true, true),
                charity(BRAVO, "BRAVO BOOKS", 2_000_000L, "-5.0", true, true),
                // not classic (mainly religious), but its reports are in
                charity(CHURCH, "CHARLIE CHURCH", 300_000L, null, false, true),
                charity(DELTA, "DELTA DOGS", 8_000L, "50.0", true, true),
                charity(ECHO, "ECHO EARTH", null, null, true, true),
                // classic, but its accounts are overdue
                charity(FOXTROT, "FOXTROT FRIENDS", 60_000L, "5.0", true, false)).iterator());
        store.insertClassifications(List.of(
                new ClassificationRecord(ALPHA, 111), new ClassificationRecord(ALPHA, 201),
                new ClassificationRecord(BRAVO, 102), new ClassificationRecord(BRAVO, 202),
                new ClassificationRecord(CHURCH, 108),
                new ClassificationRecord(DELTA, 111), new ClassificationRecord(DELTA, 202),
                new ClassificationRecord(ECHO, 112), new ClassificationRecord(ECHO, 207)).iterator());
        store.insertAreas(List.of(
                new AreaRecord(ALPHA, "Leeds City"),
                new AreaRecord(BRAVO, "Throughout London"), new AreaRecord(BRAVO, "Kenya"),
                new AreaRecord(CHURCH, "Leeds City"),
                new AreaRecord(DELTA, "Cardiff")).iterator());
        // DELTA DOGS has a charities row (no id: Postgres numbers it)
        deltaWithCharitiesRow = entityManager.persist(new Charity(null, "Delta Dogs (market test)", DELTA, 0));
        entityManager.flush();
    }

    private static CharityRecord charity(long number, String name, Long income, String change, boolean classic,
                                         boolean inGoodStanding) {
        return new CharityRecord(number, name, null, null, income, income == null ? null : income / 2, null,
                change == null ? null : new BigDecimal(change), MarketDataMapper.incomeBand(income), false, false,
                inGoodStanding ? "Submission Received" : "Submission Overdue", classic, inGoodStanding, IMPORTED,
                false, false, false, null);
    }

    private List<Long> search(MarketFilter filter) {
        return service.search(filter).stream().map(CharityMarketSummary::registeredNumber).toList();
    }

    @Test
    void defaultFilterIsClassicAndInGoodStandingSortedByName() {
        assertThat(search(MarketFilter.builder().build())).containsExactly(ALPHA, BRAVO, DELTA, ECHO);
    }

    @Test
    void classicOnlyCanBeTurnedOff() {
        assertThat(search(MarketFilter.builder().classicOnly(false).build()))
                .containsExactly(ALPHA, BRAVO, CHURCH, DELTA, ECHO);
    }

    @Test
    void inGoodStandingOnlyCanBeTurnedOff() {
        assertThat(search(MarketFilter.builder().inGoodStandingOnly(false).build()))
                .containsExactly(ALPHA, BRAVO, DELTA, ECHO, FOXTROT);
    }

    @Test
    void bothFlagsOffIncludesEveryone() {
        assertThat(search(MarketFilter.builder().classicOnly(false).inGoodStandingOnly(false).build()))
                .containsExactly(ALPHA, BRAVO, CHURCH, DELTA, ECHO, FOXTROT);
    }

    @Test
    void filtersByCategoryMatchingAnyGiven() {
        assertThat(search(MarketFilter.builder().categories(Set.of(CharityCategory.ANIMALS)).build()))
                .containsExactly(ALPHA, DELTA);
        assertThat(search(MarketFilter.builder()
                .categories(Set.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT)).build()))
                .containsExactly(ALPHA, DELTA, ECHO);
    }

    @Test
    void filtersByBeneficiary() {
        assertThat(search(MarketFilter.builder().beneficiaries(Set.of(CharityBeneficiary.ELDERLY)).build()))
                .containsExactly(BRAVO, DELTA);
    }

    @Test
    void filtersByArea() {
        assertThat(search(MarketFilter.builder().areas(Set.of(LEEDS)).build())).containsExactly(ALPHA);
        assertThat(search(MarketFilter.builder().areas(Set.of(LEEDS, KENYA)).build())).containsExactly(ALPHA, BRAVO);
    }

    @Test
    void filtersByIncomeRange() {
        assertThat(search(MarketFilter.builder().minIncome(10_000L).build())).containsExactly(ALPHA, BRAVO);
        assertThat(search(MarketFilter.builder().maxIncome(100_000L).build())).containsExactly(ALPHA, DELTA);
        assertThat(search(MarketFilter.builder().minIncome(10_000L).maxIncome(100_000L).build()))
                .containsExactly(ALPHA);
    }

    @Test
    void filtersCombine() {
        assertThat(search(MarketFilter.builder()
                .categories(Set.of(CharityCategory.ANIMALS))
                .beneficiaries(Set.of(CharityBeneficiary.ELDERLY))
                .areas(Set.of(CARDIFF))
                .build())).containsExactly(DELTA);
        assertThat(search(MarketFilter.builder()
                .categories(Set.of(CharityCategory.ANIMALS))
                .minIncome(10_000L)
                .build())).containsExactly(ALPHA);
        assertThat(search(MarketFilter.builder()
                .areas(Set.of(LEEDS))
                .classicOnly(false)
                .categories(Set.of(CharityCategory.RELIGION))
                .build())).containsExactly(CHURCH);
    }

    @Test
    void sortsByIncomeHighestFirstWithUnknownLast() {
        assertThat(search(MarketFilter.builder().sort(MarketSort.INCOME).build()))
                .containsExactly(BRAVO, ALPHA, DELTA, ECHO);
    }

    @Test
    void sortsByIncomeChangeHighestFirstWithUnknownLast() {
        assertThat(search(MarketFilter.builder().sort(MarketSort.INCOME_CHANGE).build()))
                .containsExactly(DELTA, ALPHA, BRAVO, ECHO);
    }

    @Test
    void limitCapsTheResults() {
        assertThat(search(MarketFilter.builder().limit(2).build())).containsExactly(ALPHA, BRAVO);
    }

    @Test
    void limitDefaultsTo50AndIsCappedAt200() {
        assertThat(MarketFilter.builder().build().limit()).isEqualTo(50);
        assertThat(MarketFilter.builder().limit(500).build().limit()).isEqualTo(200);
        assertThat(MarketFilter.builder().limit(0).build().limit()).isEqualTo(1);
    }

    @Test
    void summaryUsesThePreferenceTypes() {
        CharityMarketSummary bravo = service.findByRegisteredNumber(BRAVO).orElseThrow();

        assertThat(bravo.name()).isEqualTo("BRAVO BOOKS");
        assertThat(bravo.incomeBand()).isEqualTo("1m-5m");
        assertThat(bravo.latestIncome()).isEqualTo(2_000_000L);
        assertThat(bravo.latestExpenditure()).isEqualTo(1_000_000L);
        assertThat(bravo.incomeChangePct()).isEqualByComparingTo("-5.0");
        assertThat(bravo.categories()).containsExactly(CharityCategory.EDUCATION);
        assertThat(bravo.beneficiaries()).containsExactly(CharityBeneficiary.ELDERLY);
        assertThat(bravo.areas()).containsExactlyInAnyOrder(LONDON, KENYA);
        assertThat(bravo.classic()).isTrue();
        assertThat(bravo.inGoodStanding()).isTrue();
        assertThat(bravo.charityId()).isNull();
        assertThat(bravo.importedAt()).isEqualTo(IMPORTED);
    }

    @Test
    void summaryHasTheCharityIdFromTheCharitiesRow() {
        assertThat(service.findByRegisteredNumber(DELTA).orElseThrow().charityId())
                .isNotNull().isEqualTo(deltaWithCharitiesRow.getId());
    }

    @Test
    void findIncludesCharitiesFailingEitherFlag() {
        assertThat(service.findByRegisteredNumber(CHURCH)).hasValueSatisfying(c -> {
            assertThat(c.classic()).isFalse();
            assertThat(c.inGoodStanding()).isTrue();
        });
        assertThat(service.findByRegisteredNumber(FOXTROT)).hasValueSatisfying(c -> {
            assertThat(c.classic()).isTrue();
            assertThat(c.inGoodStanding()).isFalse();
        });
    }

    @Test
    void findUnknownNumberIsEmpty() {
        assertThat(service.findByRegisteredNumber(1L)).isEmpty();
    }

    @Test
    void areaLooksUpCatalogAreasByExactName() {
        assertThat(service.area("Leeds City")).contains(LEEDS);
        assertThat(service.area("Kenya")).contains(KENYA);
        assertThat(service.area("Atlantis")).isEmpty();
        assertThat(service.area(null)).isEmpty();
    }

    // Only the "What" codes (101-117) count as causes; charities without market data are left out
    @Test
    void causesOfKeepsWhatCodesOnly() {
        assertThat(service.causesOf(List.of(ALPHA, ECHO, 1L))).isEqualTo(java.util.Map.of(
                ALPHA, List.of(CharityCategory.ANIMALS),
                ECHO, List.of(CharityCategory.ENVIRONMENT)));
        assertThat(service.causesOf(List.of())).isEmpty();
    }

    // The website the logo lookup starts from (CharityLogoService), as the market import stored it
    @Test
    void charityLogoRepositoryReadsTheImportedWebsite() {
        jdbc.update("UPDATE charity_market_data SET website = 'https://www.alpha.org.uk' WHERE registered_number = ?",
                ALPHA);

        assertThat(charityLogoRepository.findWebsite(ALPHA)).contains("https://www.alpha.org.uk");
        assertThat(charityLogoRepository.findWebsite(BRAVO)).isEmpty();
        assertThat(charityLogoRepository.findWebsite(1L)).isEmpty();
    }
}
