package com.example.project_charity.market;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.market.MarketMethodology.IndexRules;
import com.example.project_charity.market.MarketMethodology.Methodology;
import com.example.project_charity.market.MarketMethodology.TrustCheckRule;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.UserPreferences;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MarketIndexController.class)
@Import({SecurityConfig.class, MarketDataControllerTest.TestOAuthConfig.class, MarketIndexCatalog.class,
        MarketIndexThresholds.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class MarketIndexControllerTest {

    private static final CharityMarketSummary BEES = new CharityMarketSummary(1001L, "SAVE THE BEES", "50k-100k",
            60_000L, 50_000L, new BigDecimal("15.0"), List.of(CharityCategory.ANIMALS), List.of(), List.of(), true,
            true, false, Instant.parse("2026-12-10T04:30:00Z"),
            List.of(new TrustCheckResult(TrustCheck.FILES_ON_TIME, true),
                    new TrustCheckResult(TrustCheck.GIFT_AID, false)));

    private static final IndexResult HIDDEN_GEMS = new IndexResult("hidden-gems", "Hidden Gems", "Small ones",
            false, false, List.of(BEES));

    private static final UserPreferences ANIMAL_LOVER =
            new UserPreferences(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Leeds City"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketIndexService service;

    @MockitoBean
    private MarketMethodology methodology;

    @MockitoBean
    private CategoryPreferenceService preferences;

    // NavModelAdvice and AccountRoleResolver need these in every @WebMvcTest
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @Test
    void listsTheIndices() throws Exception {
        when(service.listIndices()).thenReturn(List.of(new IndexOverview("hidden-gems", "Hidden Gems", "Small ones",
                1234)));

        mockMvc.perform(get("/api/markets/indices").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("hidden-gems"))
                .andExpect(jsonPath("$[0].name").value("Hidden Gems"))
                .andExpect(jsonPath("$[0].description").value("Small ones"))
                .andExpect(jsonPath("$[0].charityCount").value(1234));
    }

    @Test
    void getsAnIndexWithTrustChecklistsAndTheDefaultLimit() throws Exception {
        when(service.getIndex("hidden-gems", 50, Optional.empty())).thenReturn(Optional.of(HIDDEN_GEMS));

        mockMvc.perform(get("/api/markets/indices/hidden-gems").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("hidden-gems"))
                .andExpect(jsonPath("$.personal").value(false))
                .andExpect(jsonPath("$.needsPreferences").value(false))
                .andExpect(jsonPath("$.charities[0].registeredNumber").value(1001))
                .andExpect(jsonPath("$.charities[0].trustChecks[0].check").value("FILES_ON_TIME"))
                .andExpect(jsonPath("$.charities[0].trustChecks[0].passed").value(true))
                .andExpect(jsonPath("$.charities[0].trustChecks[1].check").value("GIFT_AID"))
                .andExpect(jsonPath("$.charities[0].trustChecks[1].passed").value(false));

        // A public index never looks the user up
        verifyNoInteractions(preferences);
    }

    @Test
    void limitIsPassedOn() throws Exception {
        when(service.getIndex("hidden-gems", 5, Optional.empty())).thenReturn(Optional.of(HIDDEN_GEMS));

        mockMvc.perform(get("/api/markets/indices/hidden-gems").param("limit", "5").with(oidcLogin()))
                .andExpect(status().isOk());
    }

    @Test
    void limitOutside1To50Is400() throws Exception {
        for (String limit : List.of("0", "51", "-1", "lots")) {
            mockMvc.perform(get("/api/markets/indices/hidden-gems").param("limit", limit).with(oidcLogin()))
                    .andExpect(status().isBadRequest());
        }
        verify(service, never()).getIndex(anyString(), anyInt(), any());
    }

    @Test
    void unknownIndexIs404() throws Exception {
        when(service.getIndex(eq("penny-stocks"), anyInt(), any())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/markets/indices/penny-stocks").with(oidcLogin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void forYouUsesTheUserAccountsSavedPreferences() throws Exception {
        User user = new User("auth0|ada", "ada", "ada@example.com", 100);
        user.setId(7L);
        when(userRepository.findByAuth0Id("auth0|ada")).thenReturn(Optional.of(user));
        when(preferences.preferencesFor(7L)).thenReturn(ANIMAL_LOVER);
        when(service.getIndex("for-you", 50, Optional.of(ANIMAL_LOVER))).thenReturn(Optional.of(
                new IndexResult("for-you", "For You", "Yours", true, false, List.of(BEES))));

        mockMvc.perform(get("/api/markets/indices/for-you").with(oidcLogin().idToken(t -> t.subject("auth0|ada"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personal").value(true))
                .andExpect(jsonPath("$.charities[0].name").value("SAVE THE BEES"));
    }

    @Test
    void charityAccountsGetNeedsPreferences() throws Exception {
        // a charity account has no users row
        when(userRepository.findByAuth0Id("auth0|charity")).thenReturn(Optional.empty());
        when(service.getIndex("local-heroes", 50, Optional.empty())).thenReturn(Optional.of(
                new IndexResult("local-heroes", "Local Heroes", "Local", true, true, List.of())));

        mockMvc.perform(get("/api/markets/indices/local-heroes")
                        .with(oidcLogin().idToken(t -> t.subject("auth0|charity"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsPreferences").value(true))
                .andExpect(jsonPath("$.charities").isEmpty());

        verifyNoInteractions(preferences);
    }

    @Test
    void methodologyIsReturned() throws Exception {
        when(methodology.methodology()).thenReturn(new Methodology(MarketMethodology.DATA_SOURCE,
                Instant.parse("2026-12-10T04:30:00Z"), List.of("Active: latest income above £0"),
                List.of(new IndexRules("hidden-gems", "Hidden Gems", "Small ones",
                        List.of("Income from £1,000 to £100,000."))),
                List.of(TrustCheck.GIFT_AID),
                List.of(new TrustCheckRule(TrustCheck.GIFT_AID, "Gift Aid", "Registered with HMRC for Gift Aid.")),
                List.of("Impact"), List.of()));

        mockMvc.perform(get("/api/markets/methodology").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataSource")
                        .value("Charity Commission Register of Charities, Open Government Licence v3.0"))
                .andExpect(jsonPath("$.lastImportedAt").value("2026-12-10T04:30:00Z"))
                .andExpect(jsonPath("$.indices[0].rules[0]").value("Income from £1,000 to £100,000."))
                .andExpect(jsonPath("$.trustChecksInUse[0]").value("GIFT_AID"))
                .andExpect(jsonPath("$.trustChecks[0].rule").value("Registered with HMRC for Gift Aid."))
                .andExpect(jsonPath("$.cantMeasure[0]").value("Impact"));
    }

    @Test
    void loggedOutUsersAreRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/api/markets/indices")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/api/markets/indices/hidden-gems")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/api/markets/methodology")).andExpect(status().is3xxRedirection());
    }
}
