package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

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

    // Needed by NavModelAdvice (the shared header's points badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CharityProfileService charityProfileService;

    private static final CharityProfile OXFAM = CharityProfile.builder()
            .registeredNumber(202918).name("OXFAM").activities("Working to end poverty.")
            .address("Oxfam House, OX4 2JY").phone("0300 200 1300").email("enquiries@oxfam.org.uk")
            .website("https://www.oxfam.org.uk")
            .whatItDoes(List.of("Overseas Aid/famine Relief"))
            .whoItHelps(List.of("The General Public/mankind"))
            .howItHelps(List.of("Provides Services"))
            .build();

    private static final CharityProfile OXFAM_IN_FULL = OXFAM.toBuilder()
            .charityType("Charitable company").registeredSince("7 September 1965")
            .otherNames(List.of("OXFAM GB"))
            .warnings(List.of("This charity's annual return or accounts are overdue."))
            .areasInUk(List.of("Throughout England"))
            .countriesByContinent(Map.of("Africa", List.of("Kenya", "Uganda")))
            .charitableObjects("To relieve poverty.")
            .giftAid(true)
            .finances(new CharityProfile.Finances("31 March 2025", 339_366_903L, 362_636_196L))
            .spending(List.of(new CharityProfile.Share("Charitable activities", 300, 77)))
            .incomeSources(List.of(new CharityProfile.Share("Donations and legacies", 200, 50)))
            .governmentFunding(25_000_000L)
            .history(List.of(new CharityProfile.FinancialYear("Mar 2025", 400, 390, 100, 98)))
            .people(new CharityProfile.People(4084L, 28920L, 10L))
            .payBands(List.of(new CharityProfile.PayBand("£60,001 – £70,000", 50)))
            .trustees(List.of("Jane Smith"))
            .policies(List.of("Safeguarding vulnerable beneficiaries"))
            .otherRegulators(List.of(new CharityProfile.Link("Ofsted", "https://www.ofsted.gov.uk")))
            .regulatoryReports(List.of(new CharityProfile.Report("Official warning", "https://example.org/r", "5 January 2023")))
            .build();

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
        CharityProfile noContact = CharityProfile.builder().registeredNumber(1).name("Quiet Charity").build();
        when(charityProfileService.findClassicCharity(1)).thenReturn(Optional.of(noContact));

        mockMvc.perform(get("/charities/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No public contact details")))
                .andExpect(content().string(not(containsString("mailto:"))))
                .andExpect(content().string(not(containsString("At a glance"))))
                .andExpect(content().string(not(containsString("Where it works"))))
                .andExpect(content().string(not(containsString("People and governance"))));
    }

    @Test
    public void testCharityPageShowsEveryExtraSection() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM_IN_FULL));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Registered since")))
                .andExpect(content().string(containsString("7 September 1965")))
                .andExpect(content().string(containsString("Also known as")))
                .andExpect(content().string(containsString("accounts are overdue")))
                .andExpect(content().string(containsString("Throughout England")))
                .andExpect(content().string(containsString("Kenya, Uganda")))
                .andExpect(content().string(containsString("To relieve poverty.")))
                .andExpect(content().string(containsString("Registered with HMRC")))
                .andExpect(content().string(containsString("£339,366,903")))
                .andExpect(content().string(containsString("77%")))
                .andExpect(content().string(containsString("£25,000,000")))
                .andExpect(content().string(containsString("Mar 2025")))
                .andExpect(content().string(containsString("28,920")))
                .andExpect(content().string(containsString("£60,001 – £70,000")))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("Safeguarding vulnerable beneficiaries")))
                .andExpect(content().string(containsString("https://www.ofsted.gov.uk")))
                .andExpect(content().string(containsString("Official warning")));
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

    // --- Random charity button ---

    @Test
    public void testCharitiesPageHasRandomCharityButton() throws Exception {
        mockMvc.perform(get("/charities"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/charities/random\"")))
                .andExpect(content().string(containsString("Show me a random charity")));
    }

    @Test
    public void testRandomCharityRedirectsToItsPage() throws Exception {
        when(charityProfileService.randomClassicCharity()).thenReturn(OptionalLong.of(202918));

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/charities/202918"));
    }

    @Test
    public void testRandomCharityGoesBackToCharitiesWithAMessageWhenNoneFound() throws Exception {
        when(charityProfileService.randomClassicCharity()).thenReturn(OptionalLong.empty());

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/charities"))
                .andExpect(flash().attribute("message", CharitiesPageController.NO_RANDOM_CHARITY));
    }

    @Test
    public void testRandomCharityMessageIsShownOnCharitiesPage() throws Exception {
        mockMvc.perform(get("/charities").flashAttr("message", CharitiesPageController.NO_RANDOM_CHARITY))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("We couldn&#39;t pick a random charity just now.")));
    }

    @Test
    public void testRandomCharityShowsUnavailablePageWhenCommissionIsDown() throws Exception {
        when(charityProfileService.randomClassicCharity())
                .thenThrow(new CharityCommissionUnavailableException("down", null));

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(view().name("charities/unavailable"));
    }
}
