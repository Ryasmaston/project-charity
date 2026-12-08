package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityOverviewResponse;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.charitycommission.Classification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharityProfileServiceTest {

    private CharityCommissionClient client;
    private CharityProfileService service;

    private static final CharityDetailsResponse OXFAM = new CharityDetailsResponse(
            202918L, " OXFAM ", "R", "Charitable company",
            "Oxfam", "2600 John Smith Drive", " ", "Oxford", null, "OX4 2JY",
            "08703332444", "heretohelp@oxfam.org.uk", "www.oxfam.org.uk",
            List.of(new Classification("What", "105", "The Prevention Or Relief Of Poverty"),
                    new Classification("What", "106", "Overseas Aid/famine Relief"),
                    new Classification("Who", "207", "The General Public/mankind"),
                    new Classification("How", "303", "Provides Services")));

    private static CharityDetailsResponse details(long number, String name, String... whatCodes) {
        return new CharityDetailsResponse(number, name, "R", null, null, null, null, null, null, null,
                null, null, null,
                java.util.Arrays.stream(whatCodes).map(c -> new Classification("What", c, "desc " + c)).toList());
    }

    @BeforeEach
    void setUp() {
        client = mock(CharityCommissionClient.class);
        service = new CharityProfileService(client, new ClassicCharityPolicy());
    }

    @Test
    void buildsProfileForClassicCharity() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getOverview(202918)).thenReturn(Optional.of(new CharityOverviewResponse("Working to end poverty.")));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.registeredNumber()).isEqualTo(202918);
        assertThat(profile.name()).isEqualTo("OXFAM");
        assertThat(profile.activities()).isEqualTo("Working to end poverty.");
        assertThat(profile.address()).isEqualTo("Oxfam, 2600 John Smith Drive, Oxford, OX4 2JY");
        assertThat(profile.phone()).isEqualTo("08703332444");
        assertThat(profile.email()).isEqualTo("heretohelp@oxfam.org.uk");
        assertThat(profile.website()).isEqualTo("https://www.oxfam.org.uk");
        assertThat(profile.whatItDoes()).containsExactly("The Prevention Or Relief Of Poverty", "Overseas Aid/famine Relief");
        assertThat(profile.whoItHelps()).containsExactly("The General Public/mankind");
        assertThat(profile.howItHelps()).containsExactly("Provides Services");
    }

    @Test
    void missingOverviewAndContactDetailsLeaveFieldsBlank() {
        when(client.getCharityDetails(7)).thenReturn(Optional.of(details(7, "Quiet Charity", "105")));
        when(client.getOverview(7)).thenReturn(Optional.empty());

        CharityProfile profile = service.findClassicCharity(7).orElseThrow();

        assertThat(profile.activities()).isNull();
        assertThat(profile.address()).isNull();
        assertThat(profile.phone()).isNull();
        assertThat(profile.website()).isNull();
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
}
