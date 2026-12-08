package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CharitiesPageController.class)
@AutoConfigureMockMvc(addFilters = false)
public class CharitiesPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CharityRepository charityRepository;

    @MockitoBean
    private CharityProfileService charityProfileService;

    private static final CharityProfile OXFAM = new CharityProfile(
            202918, "OXFAM", "Working to end poverty.",
            "Oxfam House, OX4 2JY", "0300 200 1300", "enquiries@oxfam.org.uk", "https://www.oxfam.org.uk",
            List.of("Overseas Aid/famine Relief"), List.of("The General Public/mankind"), List.of("Provides Services"));

    @Test
    public void testGetCharitiesReturnsCharitiesView() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/charities"))
                .andExpect(status().isOk())
                .andExpect(view().name("charities/charities"));
    }

    @Test
    public void testGetCharitiesAddsAllCharitiesToModel() throws Exception {
        Charity oxfam = new Charity(null, "Oxfam", 100);
        Charity shelter = new Charity(null, "Shelter", 250);
        List<Charity> charities = List.of(oxfam, shelter);
        when(charityRepository.findAll()).thenReturn(charities);

        mockMvc.perform(get("/charities"))
                .andExpect(model().attribute("charities", charities));

        verify(charityRepository).findAll();
    }

    @Test
    public void testGetCharitiesShowsCharityNamesOnPage() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of(
                new Charity(null, "Oxfam", 100),
                new Charity(null, "Shelter", 250)));

        mockMvc.perform(get("/charities"))
                .andExpect(content().string(containsString("Oxfam")))
                .andExpect(content().string(containsString("Shelter")));
    }

    @Test
    public void testGetCharitiesShowsMessageWhenThereAreNone() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/charities"))
                .andExpect(content().string(containsString("No charities yet")));
    }

    @Test
    public void testCharityPageShowsProfile() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(view().name("charities/show"))
                .andExpect(model().attribute("charity", OXFAM))
                .andExpect(content().string(containsString("OXFAM")))
                .andExpect(content().string(containsString("Working to end poverty.")))
                .andExpect(content().string(containsString("Overseas Aid/famine Relief")))
                .andExpect(content().string(containsString("Oxfam House, OX4 2JY")))
                .andExpect(content().string(containsString("tel:0300 200 1300")))
                .andExpect(content().string(containsString("mailto:enquiries@oxfam.org.uk")))
                .andExpect(content().string(containsString("https://www.oxfam.org.uk")));
    }

    @Test
    public void testCharityPageHidesMissingContactDetails() throws Exception {
        CharityProfile noContact = new CharityProfile(1, "Quiet Charity", null, null, null, null, null,
                List.of(), List.of(), List.of());
        when(charityProfileService.findClassicCharity(1)).thenReturn(Optional.of(noContact));

        mockMvc.perform(get("/charities/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No public contact details")))
                .andExpect(content().string(not(containsString("mailto:"))));
    }

    @Test
    public void testExcludedOrUnknownCharityIs404() throws Exception {
        when(charityProfileService.findClassicCharity(1139086)).thenReturn(Optional.empty());

        mockMvc.perform(get("/charities/1139086"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testApiOutageIs503() throws Exception {
        when(charityProfileService.findClassicCharity(202918))
                .thenThrow(new CharityCommissionUnavailableException("down", null));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(view().name("charities/unavailable"));
    }

    @Test
    public void testSearchShowsLinkedResults() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());
        List<CharitySearchResult> results = List.of(new CharitySearchResult(202918L, 0, "OXFAM", "R"));
        when(charityProfileService.searchClassic("oxfam")).thenReturn(results);

        mockMvc.perform(get("/charities").param("q", "oxfam"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("searchResults", results))
                .andExpect(content().string(containsString("href=\"/charities/202918\"")));
    }

    @Test
    public void testSearchWithNoMatchesSaysSo() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());
        when(charityProfileService.searchClassic("zzz")).thenReturn(List.of());

        mockMvc.perform(get("/charities").param("q", "zzz"))
                .andExpect(content().string(containsString("No matching charities")));
    }

    @Test
    public void testNoSearchWithoutQuery() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/charities"))
                .andExpect(model().attributeDoesNotExist("searchResults"));
        verify(charityProfileService, never()).searchClassic(anyString());
    }
}
