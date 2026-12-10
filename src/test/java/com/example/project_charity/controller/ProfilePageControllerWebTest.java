package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.UserPreferences;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ProfilePageController.class)
// The real area catalog, so the page is rendered from the real reference list
@Import({SecurityConfig.class, OperatingAreaCatalog.class, ProfilePageControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class ProfilePageControllerWebTest {

    @TestConfiguration
    static class TestOAuthConfig {
        @Bean
        ClientRegistrationRepository clientRegistrationRepository() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("okta")
                    .clientId("test-client-id")
                    .clientSecret("test-client-secret")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .scope("openid", "profile", "email")
                    .authorizationUri("https://test.auth0.example/authorize")
                    .tokenUri("https://test.auth0.example/oauth/token")
                    .jwkSetUri("https://test.auth0.example/.well-known/jwks.json")
                    .userNameAttributeName("sub")
                    .build());
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private TransactionService transactionService;
    @MockitoBean
    private CategoryPreferenceService preferenceService;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1500);

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    private Transaction donation(long id, String charityName, int amount) {
        Charity charity = new Charity(null, charityName, 0);
        charity.setId(id + 100);
        Transaction t = new Transaction(alice, charity, amount);
        t.setId(id);
        t.setCreatedAt(Instant.parse("2026-12-01T10:15:00Z"));
        return t;
    }

    @Test
    void unauthenticatedRequestRedirectsToLogin() throws Exception {
        mvc.perform(get("/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
    }

    @Test
    void charityAccountsCannotSeeTheProfilePage() throws Exception {
        mvc.perform(get("/profile").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());
    }

    // The shared header: Profile is current, and the points badge links to this page's top-up form
    @Test
    void usesTheSharedHeaderWithThePointsBadge() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(new UserPreferences(Set.of(), Set.of(), Set.of()));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<a href=\"/profile\" class=\"font-medium text-stone-900\" aria-current=\"page\">Profile</a>")))
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"text-stone-500 hover:text-stone-900\">Pies</a>")))
                .andExpect(content().string(containsString(">1,500 pts</span>")))
                .andExpect(content().string(containsString("<section id=\"top-up\"")));
    }

    @Test
    void showsBalancePreferencesAndFullHistory() throws Exception {
        UserPreferences saved = new UserPreferences(Set.of(CharityCategory.ANIMALS),
                Set.of(CharityBeneficiary.CHILDREN), Set.of("Throughout London", "Leeds City"));
        when(preferenceService.preferencesFor(1L)).thenReturn(saved);
        when(transactionService.donationsBy(1L)).thenReturn(List.of(
                donation(2L, "Save the Bees", 250), donation(1L, "Shelter", 1200)));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(view().name("profile/index"))
                .andExpect(model().attribute("points", 1500))
                .andExpect(model().attribute("preferences", saved))
                .andExpect(content().string(containsString("alice@example.com")))
                .andExpect(content().string(containsString("1,500")))
                .andExpect(content().string(containsString("Save the Bees")))
                .andExpect(content().string(containsString("Shelter")))
                .andExpect(content().string(containsString("1,200")))
                .andExpect(content().string(containsString("1 Dec 2026, 10:15")))
                // ticked preference is checked, others aren't
                .andExpect(content().string(matchesPattern("(?s).*value=\"ANIMALS\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"ENVIRONMENT\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"CHILDREN\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"ELDERLY\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Throughout London\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Leeds City\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Cardiff\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(containsString("Elderly / old people")))
                .andExpect(content().string(containsString("Throughout England And Wales")))
                // UK / Global switch, opening on UK because UK areas are saved
                .andExpect(model().attribute("whereScope", "uk"))
                .andExpect(content().string(containsString("data-scope=\"global\"")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Kenya\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(containsString("North America")))
                .andExpect(content().string(containsString("Environment / conservation / heritage")));
    }

    @Test
    void opensOnGlobalWhenOnlyCountriesAreSaved() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(), Set.of(), Set.of("Kenya", "Scotland")));
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("whereScope", "global"))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Kenya\"\\s+class=\"[^\"]*\" checked=\"checked\".*")));
    }

    @Test
    void opensOnUkWhenUkAreasAndCountriesAreSaved() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(), Set.of(), Set.of("Kenya", "Cardiff")));
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(model().attribute("whereScope", "uk"));
    }

    @Test
    void showsEmptyHistoryMessage() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("You haven't donated any points yet.")));
    }

    @Test
    void unknownLocalUserIs404() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isNotFound());
    }

    @Test
    void savesChosenCategories() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice())
                        .param("categories", "ANIMALS", "HEALTH")
                        .param("beneficiaries", "CHILDREN")
                        .param("areas", "Throughout Wales", "Cardiff", "Kenya"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Preferences saved"));

        verify(preferenceService).setPreferences(1L, List.of(CharityCategory.ANIMALS, CharityCategory.HEALTH),
                List.of(CharityBeneficiary.CHILDREN), List.of("Throughout Wales", "Cardiff", "Kenya"));
    }

    @Test
    void savingWithNothingTickedClearsPreferences() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()))
                .andExpect(redirectedUrl("/profile"));

        verify(preferenceService).setPreferences(1L, List.of(), List.of(), List.of());
    }

    @Test
    void unknownCategoryIsRejected() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()).param("categories", "NOT_A_CATEGORY"))
                .andExpect(status().isBadRequest());

        verify(preferenceService, never()).setPreferences(anyLong(), any(), any(), any());
    }

    @Test
    void unknownBeneficiaryIsRejected() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()).param("beneficiaries", "NOT_A_GROUP"))
                .andExpect(status().isBadRequest());

        verify(preferenceService, never()).setPreferences(anyLong(), any(), any(), any());
    }

    @Test
    void unknownAreaShowsAnError() throws Exception {
        when(preferenceService.setPreferences(1L, List.of(), List.of(), List.of("Atlantis")))
                .thenThrow(new IllegalArgumentException("Unknown area: Atlantis"));

        mvc.perform(post("/profile/preferences").with(asAlice()).param("areas", "Atlantis"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("error", "Some of those areas aren't ones we know. Nothing was saved."))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    void topUpAddsPoints() throws Exception {
        mvc.perform(post("/profile/top-up").with(asAlice()).param("amount", "500"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Added 500 points"));

        verify(userService).addPoints(1L, 500);
    }

    @Test
    void topUpRejectsOutOfRangeAmounts() throws Exception {
        for (String amount : List.of("0", "-5", "10001")) {
            mvc.perform(post("/profile/top-up").with(asAlice()).param("amount", amount))
                    .andExpect(redirectedUrl("/profile"))
                    .andExpect(flash().attribute("error", "Enter a whole number of points from 1 to 10000"));
        }
        mvc.perform(post("/profile/top-up").with(asAlice()))
                .andExpect(flash().attribute("error", "Enter a whole number of points from 1 to 10000"));

        verify(userService, never()).addPoints(anyLong(), anyInt());
    }

    @Test
    void charityAccountsCannotTopUpHere() throws Exception {
        mvc.perform(post("/profile/top-up").param("amount", "500").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());

        verify(userService, never()).addPoints(eq(1L), anyInt());
    }
}
