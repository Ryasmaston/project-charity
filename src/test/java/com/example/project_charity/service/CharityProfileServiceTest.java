package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Country;
import com.example.project_charity.charitycommission.CharityDetailsResponse.LocalAuthority;
import com.example.project_charity.charitycommission.CharityDetailsResponse.OtherName;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Region;
import com.example.project_charity.charitycommission.CharityDetailsResponse.TrusteeName;
import com.example.project_charity.charitycommission.CharityOverviewResponse;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.charitycommission.CharityDetailsResponse.Classification;
import com.example.project_charity.charitycommission.RegisterResponses.FinancialYearResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GoverningDocumentResponse;
import com.example.project_charity.charitycommission.RegisterResponses.GovernanceResponse;
import com.example.project_charity.charitycommission.RegisterResponses.OtherRegulatorResponse;
import com.example.project_charity.charitycommission.RegisterResponses.PolicyResponse;
import com.example.project_charity.charitycommission.RegisterResponses.RegulatoryReportResponse;
import com.example.project_charity.register.CharityNameIndex;
import com.example.project_charity.register.RegisterCharity;
import com.example.project_charity.service.CharityProfile.FinancialYear;
import com.example.project_charity.service.CharityProfile.Link;
import com.example.project_charity.service.CharityProfile.PayBand;
import com.example.project_charity.service.CharityProfile.People;
import com.example.project_charity.service.CharityProfile.Report;
import com.example.project_charity.service.CharityProfile.Share;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharityProfileServiceTest {

    private CharityCommissionClient client;
    private CharityProfileService service;
    private CharityNameIndex nameIndex;

    private static final CharityDetailsResponse OXFAM = CharityDetailsResponse.builder()
            .registeredNumber(202918L).name(" OXFAM ").registrationStatus("R").charityType("Charitable company")
            .dateOfRegistration("1965-09-07T00:00:00").reportingStatus("Submission Received")
            .latestYearEnd("2025-03-31T00:00:00").latestIncome(339_366_903L).latestExpenditure(362_636_196L)
            .addressLine1("Oxfam").addressLine2("2600 John Smith Drive").addressLine3(" ").addressLine4("Oxford")
            .postcode("OX4 2JY")
            .phone("08703332444").email("heretohelp@oxfam.org.uk").website("www.oxfam.org.uk")
            .classifications(List.of(
                    new Classification("What", "105", "The Prevention Or Relief Of Poverty"),
                    new Classification("What", "106", "Overseas Aid/famine Relief"),
                    new Classification("Who", "207", "The General Public/mankind"),
                    new Classification("How", "303", "Provides Services")))
            .trustees(List.of(new TrusteeName("Jane Smith"), new TrusteeName(" ")))
            .otherNames(List.of(new OtherName("OXFAM GB", "W"), new OtherName("Oxford Committee", "O")))
            .countries(List.of(new Country("Kenya", "Africa"), new Country("India", "Asia"),
                    new Country("Uganda", "Africa")))
            .regions(List.of(new Region("Throughout England")))
            .build();

    private static final CharityOverviewResponse OXFAM_OVERVIEW = CharityOverviewResponse.builder()
            .activities("Working to end poverty.")
            .incomeDonationsAndLegacies(300L).incomeTrading(100L).incomeInvestments(0L)
            .incomeGovernmentGrants(20L).incomeGovernmentContracts(5L)
            .spendingCharitableActivities(75L).spendingRaisingFunds(25L).spendingOther(null)
            .employees(4084L).volunteers(28920L).trustees(10L)
            .otherFields(Map.of("band_70001_80000", 2, "band_60001_70000", 5,
                    "band_over_500000", 1, "band_100001_110000", 0, "grant_making_main_activity", false))
            .build();

    private static CharityDetailsResponse details(long number, String name, String... whatCodes) {
        return CharityDetailsResponse.builder()
                .registeredNumber(number).name(name).registrationStatus("R")
                .classifications(Arrays.stream(whatCodes).map(c -> new Classification("What", c, "desc " + c)).toList())
                .build();
    }

    @BeforeEach
    void setUp() {
        client = mock(CharityCommissionClient.class);
        nameIndex = new CharityNameIndex();
        service = new CharityProfileService(client, new ClassicCharityPolicy(), nameIndex);
    }

    @Test
    void buildsProfileForClassicCharity() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getOverview(202918)).thenReturn(Optional.of(OXFAM_OVERVIEW));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.registeredNumber()).isEqualTo(202918);
        assertThat(profile.name()).isEqualTo("OXFAM");
        assertThat(profile.charityType()).isEqualTo("Charitable company");
        assertThat(profile.registeredSince()).isEqualTo("7 September 1965");
        assertThat(profile.otherNames()).containsExactly("OXFAM GB", "Oxford Committee (former name)");
        assertThat(profile.warnings()).isEmpty();
        assertThat(profile.activities()).isEqualTo("Working to end poverty.");
        assertThat(profile.address()).isEqualTo("Oxfam, 2600 John Smith Drive, Oxford, OX4 2JY");
        assertThat(profile.phone()).isEqualTo("08703332444");
        assertThat(profile.email()).isEqualTo("heretohelp@oxfam.org.uk");
        assertThat(profile.website()).isEqualTo("https://www.oxfam.org.uk");
        assertThat(profile.whatItDoes()).containsExactly("The Prevention Or Relief Of Poverty", "Overseas Aid/famine Relief");
        assertThat(profile.whoItHelps()).containsExactly("The General Public/mankind");
        assertThat(profile.howItHelps()).containsExactly("Provides Services");
        assertThat(profile.trustees()).containsExactly("Jane Smith");
    }

    @Test
    void groupsWhereItWorks() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.areasInUk()).containsExactly("Throughout England");
        assertThat(profile.countriesByContinent()).containsExactly(
                Map.entry("Africa", List.of("Kenya", "Uganda")),
                Map.entry("Asia", List.of("India")));
    }

    @Test
    void localAuthoritiesCountAsAreasInUk() {
        when(client.getCharityDetails(1)).thenReturn(Optional.of(details(1, "Leeds Food Aid", "105").toBuilder()
                .localAuthorities(List.of(new LocalAuthority("Leeds City"), new LocalAuthority("Bradford City")))
                .build()));

        assertThat(service.findClassicCharity(1).orElseThrow().areasInUk()).containsExactly("Leeds City", "Bradford City");
    }

    @Test
    void summarisesMoneyAndPeople() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getOverview(202918)).thenReturn(Optional.of(OXFAM_OVERVIEW));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.finances()).isEqualTo(
                new CharityProfile.Finances("31 March 2025", 339_366_903L, 362_636_196L));
        assertThat(profile.spending()).containsExactly(
                new Share("Charitable activities", 75, 75), new Share("Raising funds", 25, 25));
        assertThat(profile.incomeSources()).containsExactly(
                new Share("Donations and legacies", 300, 75), new Share("Trading", 100, 25));
        assertThat(profile.governmentFunding()).isEqualTo(25L);
        assertThat(profile.people()).isEqualTo(new People(4084L, 28920L, 10L));
    }

    @Test
    void listsPayBandsLowestFirstSkippingEmptyOnes() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getOverview(202918)).thenReturn(Optional.of(OXFAM_OVERVIEW));

        assertThat(service.findClassicCharity(202918).orElseThrow().payBands()).containsExactly(
                new PayBand("£60,001 – £70,000", 5),
                new PayBand("£70,001 – £80,000", 2),
                new PayBand("Over £500,000", 1));
    }

    @Test
    void historyIsOldestFirstWithBarsScaledToBiggestFigure() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getFinancialHistory(202918)).thenReturn(List.of(
                new FinancialYearResponse("2024-03-31T00:00:00", 200L, 100L),
                new FinancialYearResponse("2023-03-31T00:00:00", 50L, null)));

        assertThat(service.findClassicCharity(202918).orElseThrow().history()).containsExactly(
                new FinancialYear("Mar 2023", 50, 0, 25, 0),
                new FinancialYear("Mar 2024", 200, 100, 100, 50));
    }

    @Test
    void includesGovernanceSections() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getPolicies(202918)).thenReturn(List.of(new PolicyResponse("Safeguarding vulnerable beneficiaries")));
        when(client.getGoverningDocument(202918)).thenReturn(Optional.of(
                new GoverningDocumentResponse("To relieve poverty.", "Worldwide")));
        when(client.getGovernance(202918)).thenReturn(Optional.of(new GovernanceResponse(true)));
        when(client.getOtherRegulators(202918)).thenReturn(List.of(new OtherRegulatorResponse("Ofsted", "www.ofsted.gov.uk")));
        when(client.getRegulatoryReports(202918)).thenReturn(List.of(
                new RegulatoryReportResponse("Official warning", null, "2023-01-05T00:00:00")));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.policies()).containsExactly("Safeguarding vulnerable beneficiaries");
        assertThat(profile.charitableObjects()).isEqualTo("To relieve poverty.");
        assertThat(profile.areaOfBenefit()).isEqualTo("Worldwide");
        assertThat(profile.giftAid()).isTrue();
        assertThat(profile.otherRegulators()).containsExactly(new Link("Ofsted", "https://www.ofsted.gov.uk"));
        assertThat(profile.regulatoryReports()).containsExactly(new Report("Official warning", null, "5 January 2023"));
    }

    @Test
    void warnsAboutTroubledCharities() {
        when(client.getCharityDetails(1)).thenReturn(Optional.of(details(1, "Troubled Charity", "105").toBuilder()
                .insolvent(true).inAdministration(true).interimManager(true)
                .reportingStatus("Submission Overdue")
                .build()));

        assertThat(service.findClassicCharity(1).orElseThrow().warnings()).hasSize(4);
    }

    @Test
    void missingOptionalDataLeavesSectionsBlank() {
        when(client.getCharityDetails(7)).thenReturn(Optional.of(details(7, "Quiet Charity", "105")));
        when(client.getOverview(7)).thenReturn(Optional.empty());

        CharityProfile profile = service.findClassicCharity(7).orElseThrow();

        assertThat(profile.activities()).isNull();
        assertThat(profile.address()).isNull();
        assertThat(profile.phone()).isNull();
        assertThat(profile.website()).isNull();
        assertThat(profile.registeredSince()).isNull();
        assertThat(profile.finances()).isNull();
        assertThat(profile.people()).isNull();
        assertThat(profile.giftAid()).isNull();
        assertThat(profile.spending()).isEmpty();
        assertThat(profile.history()).isEmpty();
        assertThat(profile.payBands()).isEmpty();
        assertThat(profile.hasContactDetails()).isFalse();
        assertThat(profile.hasWhereItWorks()).isFalse();
    }

    @Test
    void outageOnAnExtraSectionStillShowsThePage() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getOverview(202918)).thenThrow(new CharityCommissionUnavailableException("down", null));
        when(client.getPolicies(202918)).thenThrow(new CharityCommissionUnavailableException("down", null));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.name()).isEqualTo("OXFAM");
        assertThat(profile.activities()).isNull();
        assertThat(profile.policies()).isEmpty();
    }

    @Test
    void unknownCharityIsEmpty() {
        when(client.getCharityDetails(1)).thenReturn(Optional.empty());

        assertThat(service.findClassicCharity(1)).isEmpty();
    }

    @Test
    void grantMakingTrustIsEmpty() {
        when(client.getCharityDetails(9)).thenReturn(Optional.of(details(9, "THE SMITH FAMILY TRUST", "105")));
        when(client.isPrimarilyGrantMaking(9)).thenReturn(true);

        assertThat(service.findClassicCharity(9)).isEmpty();
        verify(client, never()).getOverview(anyLong());
    }

    @Test
    void trustThatIsNotMainlyGrantMakingIsKept() {
        when(client.getCharityDetails(9)).thenReturn(Optional.of(details(9, "National Trust", "112")));
        when(client.isPrimarilyGrantMaking(9)).thenReturn(false);

        assertThat(service.findClassicCharity(9)).isPresent();
    }

    @Test
    void grantMakerWithoutTrustOrFoundationNameIsKeptWithoutCheckingGrants() {
        when(client.getCharityDetails(1089464)).thenReturn(Optional.of(details(1089464, "CANCER RESEARCH UK", "103")));
        when(client.isPrimarilyGrantMaking(1089464)).thenReturn(true);

        assertThat(service.findClassicCharity(1089464)).isPresent();
        verify(client, never()).isPrimarilyGrantMaking(anyLong());
    }

    @Test
    void failedDetailChecksSkipFurtherCalls() {
        when(client.getCharityDetails(5)).thenReturn(Optional.of(details(5, "Eton College", "102")));

        assertThat(service.findClassicCharity(5)).isEmpty();
        verify(client, never()).isPrimarilyGrantMaking(anyLong());
    }

    @Test
    void searchKeepsOnlyRegisteredMainClassicCharities() {
        when(client.searchByName("ox")).thenReturn(List.of(
                new CharitySearchResult(202918L, 0, "OXFAM", "R"),
                new CharitySearchResult(202918L, 1, "OXFAM TRADING", "R"),
                new CharitySearchResult(111L, 0, "OLD OX CHARITY", "RM"),
                new CharitySearchResult(5L, 0, "OXFORD COLLEGE", "R")));
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getCharityDetails(5)).thenReturn(Optional.of(details(5, "OXFORD COLLEGE", "102")));

        assertThat(service.searchClassic(" ox ")).extracting(CharitySearchResult::name).containsExactly("OXFAM");
        verify(client, never()).getCharityDetails(111);
    }

    @Test
    void searchDoesNotLoadThePageSections() {
        when(client.searchByName("ox")).thenReturn(List.of(new CharitySearchResult(202918L, 0, "OXFAM", "R")));
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));

        assertThat(service.searchClassic("ox")).hasSize(1);
        verify(client, never()).getOverview(anyLong());
        verify(client, never()).getFinancialHistory(anyLong());
        verify(client, never()).getPolicies(anyLong());
    }

    @Test
    void searchChecksAtMostTenResults() {
        List<CharitySearchResult> many = java.util.stream.LongStream.rangeClosed(1, 25)
                .mapToObj(n -> new CharitySearchResult(n, 0, "Charity " + n, "R"))
                .toList();
        when(client.searchByName("charity")).thenReturn(many);
        when(client.getCharityDetails(anyLong())).thenReturn(Optional.of(OXFAM));

        assertThat(service.searchClassic("charity")).hasSize(CharityProfileService.MAX_SEARCH_RESULTS);
        verify(client, never()).getCharityDetails(11);
    }

    @Test
    void blankSearchDoesNotCallApi() {
        assertThat(service.searchClassic("  ")).isEmpty();
        verify(client, never()).searchByName(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void searchUsesTheFuzzyIndexOnceLoaded() {
        nameIndex.load(List.of(
                new RegisterCharity(202918, "OXFAM", 339_366_903L),
                new RegisterCharity(5, "OXFORD COLLEGE", 1_000_000L)));
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));

        assertThat(service.searchClassic("ofxam")).extracting(CharitySearchResult::registeredNumber)
                .containsExactly(202918L);
        verify(client, never()).searchByName(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void fuzzySearchDropsNonClassicCharitiesBeforeLimiting() {
        List<RegisterCharity> charities = new java.util.ArrayList<>();
        // The 5 biggest "help" charities are schools, so they must not use up the 10 result slots.
        for (long n = 1; n <= 20; n++) {
            charities.add(new RegisterCharity(n, "HELP " + n, n <= 5 ? 1_000_000_000L : 1_000L));
        }
        nameIndex.load(charities);
        when(client.getCharityDetails(anyLong())).thenAnswer(inv -> {
            long n = inv.getArgument(0);
            return Optional.of(n <= 5 ? details(n, "HELP SCHOOL " + n, "102") : details(n, "HELP " + n, "103"));
        });

        List<CharitySearchResult> results = service.searchClassic("help");

        assertThat(results).hasSize(CharityProfileService.MAX_SEARCH_RESULTS);
        assertThat(results).extracting(CharitySearchResult::registeredNumber).allMatch(n -> n > 5);
    }

    // --- Random charity ---

    private CharityProfileService randomService(long seed, RegisterCharity... charities) {
        nameIndex.load(List.of(charities));
        return new CharityProfileService(client, new ClassicCharityPolicy(), nameIndex, new SplittableRandom(seed));
    }

    @Test
    void randomCharityIsAClassicCharityFromTheIndex() {
        CharityProfileService random = randomService(1,
                new RegisterCharity(11, "LEEDS FOOD AID", 50_000L),
                new RegisterCharity(12, "ST MARY'S PARISH CHURCH", 50_000L));
        when(client.getCharityDetails(11)).thenReturn(Optional.of(details(11, "Leeds Food Aid", "105")));
        when(client.getCharityDetails(12)).thenReturn(Optional.of(details(12, "St Mary's Parish Church", "108")));

        // Whichever is picked first, the church is skipped (mainly religious)
        assertThat(random.randomClassicCharity()).hasValue(11);
    }

    @Test
    void noRandomCharityWhenNoneOfThePicksAreClassic() {
        CharityProfileService random = randomService(1,
                new RegisterCharity(12, "ST MARY'S PARISH CHURCH", 50_000L),
                new RegisterCharity(13, "GONE AWAY", 50_000L));
        when(client.getCharityDetails(12)).thenReturn(Optional.of(details(12, "St Mary's Parish Church", "108")));
        when(client.getCharityDetails(13)).thenReturn(Optional.empty());

        assertThat(random.randomClassicCharity()).isEmpty();
    }

    @Test
    void noRandomCharityBeforeTheIndexIsLoaded() {
        assertThat(randomService(1).randomClassicCharity()).isEmpty();
        verify(client, never()).getCharityDetails(anyLong());
    }

    @Test
    void randomCharityChecksAtMostFivePicks() {
        RegisterCharity[] churches = new RegisterCharity[20];
        for (int i = 0; i < churches.length; i++) {
            churches[i] = new RegisterCharity(100 + i, "PARISH CHURCH " + i, 50_000L);
            when(client.getCharityDetails(100 + i))
                    .thenReturn(Optional.of(details(100 + i, "Parish Church " + i, "108")));
        }

        assertThat(randomService(3, churches).randomClassicCharity()).isEmpty();
        verify(client, times(CharityProfileService.MAX_RANDOM_CANDIDATES)).getCharityDetails(anyLong());
    }

    @Test
    void randomCharityStopsCheckingOnceOneIsFound() {
        RegisterCharity[] charities = new RegisterCharity[20];
        for (int i = 0; i < charities.length; i++) {
            charities[i] = new RegisterCharity(200 + i, "FOOD BANK " + i, 50_000L);
            when(client.getCharityDetails(200 + i)).thenReturn(Optional.of(details(200 + i, "Food Bank " + i, "105")));
        }

        assertThat(randomService(4, charities).randomClassicCharity()).isPresent();
        verify(client, times(1)).getCharityDetails(anyLong());
    }
}
