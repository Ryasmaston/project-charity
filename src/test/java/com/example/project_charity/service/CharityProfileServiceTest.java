package com.example.project_charity.service;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityContactResponse;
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
            202918L, " OXFAM ", "R", "Charitable company", "Working to end poverty.",
            List.of(new Classification("What", "105", "The Prevention Or Relief Of Poverty"),
                    new Classification("What", "106", "Overseas Aid/famine Relief"),
                    new Classification("Who", "207", "The General Public/mankind"),
                    new Classification("How", "303", "Provides Services")));

    private static final CharityContactResponse OXFAM_CONTACT = new CharityContactResponse(
            "Oxfam House", "John Smith Drive", " ", null, null, "OX4 2JY",
            "0300 200 1300", "enquiries@oxfam.org.uk", "www.oxfam.org.uk");

    @BeforeEach
    void setUp() {
        client = mock(CharityCommissionClient.class);
        service = new CharityProfileService(client, new ClassicCharityPolicy());
    }

    @Test
    void buildsProfileForClassicCharity() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getContactInformation(202918)).thenReturn(Optional.of(OXFAM_CONTACT));

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

        assertThat(profile.registeredNumber()).isEqualTo(202918);
        assertThat(profile.name()).isEqualTo("OXFAM");
        assertThat(profile.activities()).isEqualTo("Working to end poverty.");
        assertThat(profile.address()).isEqualTo("Oxfam House, John Smith Drive, OX4 2JY");
        assertThat(profile.phone()).isEqualTo("0300 200 1300");
        assertThat(profile.email()).isEqualTo("enquiries@oxfam.org.uk");
        assertThat(profile.website()).isEqualTo("https://www.oxfam.org.uk");
        assertThat(profile.whatItDoes()).containsExactly("The Prevention Or Relief Of Poverty", "Overseas Aid/famine Relief");
        assertThat(profile.whoItHelps()).containsExactly("The General Public/mankind");
        assertThat(profile.howItHelps()).containsExactly("Provides Services");
    }

    @Test
    void missingContactDetailsLeaveFieldsBlank() {
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.getContactInformation(202918)).thenReturn(Optional.empty());

        CharityProfile profile = service.findClassicCharity(202918).orElseThrow();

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
        when(client.getCharityDetails(202918)).thenReturn(Optional.of(OXFAM));
        when(client.isPrimarilyGrantMaking(202918)).thenReturn(true);

        assertThat(service.findClassicCharity(202918)).isEmpty();
        verify(client, never()).getContactInformation(anyLong());
    }

    @Test
    void failedDetailChecksSkipFurtherCalls() {
        when(client.getCharityDetails(5)).thenReturn(Optional.of(new CharityDetailsResponse(
                5L, "Eton College", "R", null, null, List.of(new Classification("What", "102", "Education")))));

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
        when(client.getCharityDetails(5)).thenReturn(Optional.of(new CharityDetailsResponse(
                5L, "OXFORD COLLEGE", "R", null, null, List.of(new Classification("What", "102", "Education")))));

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
