package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.SavedCharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(CharityDashboardController.class)
@Import({SecurityConfig.class, CharityDashboardControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class CharityDashboardControllerWebTest {

    @TestConfiguration
    static class TestOAuthConfig {
        // A fixed "now" (ClockConfig isn't loaded by @WebMvcTest)
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-11T12:00:00Z"), ZoneOffset.UTC);
        }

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
    private CharityRepository charityRepository;
    @MockitoBean
    private TransactionRepository transactionRepository;
    @MockitoBean
    private SavedCharityRepository savedCharityRepository;
    // NavModelAdvice and AccountRoleResolver need these
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;

    private final Charity bees = new Charity("auth0|bees", "Save the Bees", 123456L, 4250);
    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 0);
    private final User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 0);

    private static OidcLoginRequestPostProcessor asCharity() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|bees"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY));
    }

    private Transaction donation(User user, int amount) {
        Transaction t = new Transaction(user, bees, amount);
        t.setCreatedAt(Instant.parse("2026-12-01T10:15:00Z"));
        return t;
    }

    @BeforeEach
    void setUp() {
        bees.setId(7L);
        when(charityRepository.findByAuth0Id("auth0|bees")).thenReturn(Optional.of(bees));
    }

    @Test
    void unauthenticatedRequestRedirectsToLogin() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
    }

    @Test
    void userAccountsCannotSeeTheDashboard() throws Exception {
        mvc.perform(get("/dashboard").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER))))
                .andExpect(status().isForbidden());
    }

    @Test
    void showsTotalsDonorsSavesAndDonations() throws Exception {
        when(transactionRepository.findByCharityIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                donation(alice, 2000), donation(bob, 1250), donation(alice, 1000)));
        when(savedCharityRepository.countByCharityId(7L)).thenReturn(5L);

        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard/index"))
                .andExpect(model().attribute("raisedPence", 4250))
                .andExpect(model().attribute("donationCount", 3))
                .andExpect(model().attribute("donorCount", 2L))
                .andExpect(model().attribute("savedCount", 5L))
                .andExpect(content().string(containsString("Save the Bees")))
                .andExpect(content().string(containsString(">£42.50<")))
                .andExpect(content().string(containsString(">£12.50<")))
                .andExpect(content().string(containsString(">alice<")))
                .andExpect(content().string(containsString(">bob<")))
                .andExpect(content().string(containsString("1 Dec 2026, 10:15")))
                .andExpect(content().string(containsString("href=\"/charities/123456\"")))
                // Chart data: the 1 Dec donations show in the daily and monthly tables the charts are drawn from
                .andExpect(content().string(containsString("data-label=\"1 Dec\" data-raised=\"4250\" data-donations=\"3\"")))
                .andExpect(content().string(containsString("data-label=\"Dec 2026\" data-raised=\"4250\" data-donations=\"3\" data-cumulative=\"4250\"")))
                .andExpect(content().string(containsString("<script src=\"/js/dashboard-chart.js\">")))
                // "View as table" lists the newest period first
                .andExpect(content().string(matchesPattern("(?s).*data-label=\"11 Dec\".*data-label=\"12 Nov\".*")))
                .andExpect(content().string(matchesPattern("(?s).*data-label=\"Dec 2026\".*data-label=\"Jan 2026\".*")))
                // The donations list is collapsible, with the count in its heading
                .andExpect(content().string(containsString("<details id=\"donations\"")))
                .andExpect(content().string(containsString(">(3)<")))
                // Dashboard is the current nav link; user-only links are hidden
                .andExpect(content().string(containsString("<a href=\"/dashboard\" class=\"block rounded-md px-3 py-2 font-medium text-stone-900 hover:bg-stone-100\" aria-current=\"page\">Dashboard</a>")))
                .andExpect(content().string(not(containsString("href=\"/profile\""))));
    }

    // Charities have no home page, so the header's first link is their dashboard, marked as the current page
    @Test
    void headerLinksToTheDashboardInPlaceOfHome() throws Exception {
        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(content().string(containsString("<a href=\"/dashboard\" class=\"font-medium text-stone-900\" aria-current=\"page\">Dashboard</a>")))
                .andExpect(content().string(not(containsString(">Home</a>"))));
    }

    @Test
    void showsEmptyStateAndHidesPublicLinkWithoutCharityNumber() throws Exception {
        bees.setCharityNumber(null);

        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No donations yet.")))
                .andExpect(content().string(not(containsString("View your public page"))));
    }

    @Test
    void showsTheSocialMediaFormWithSavedSettings() throws Exception {
        bees.setFacebookUrl("https://www.facebook.com/savethebees");
        bees.setCuratorFeedId("abc-123");

        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<form method=\"post\" action=\"/dashboard/social\"")))
                .andExpect(content().string(containsString("value=\"https://www.facebook.com/savethebees\"")))
                .andExpect(content().string(containsString("value=\"abc-123\"")))
                .andExpect(content().string(matchesPattern("(?s).*id=\"show-facebook\"[^>]*checked.*")));
    }

    @Test
    void savesNormalisedSocialSettings() throws Exception {
        mvc.perform(post("/dashboard/social").with(asCharity())
                        .param("facebookUrl", " facebook.com/SaveTheBees/ ")
                        .param("curatorFeedId", "abc-123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard#social"))
                .andExpect(flash().attribute("socialMessage", CharityDashboardController.SOCIAL_SAVED));

        verify(charityRepository).save(bees);
        assertThat(bees.getFacebookUrl()).isEqualTo("https://www.facebook.com/SaveTheBees");
        assertThat(bees.getCuratorFeedId()).isEqualTo("abc-123");
        // The checkbox wasn't ticked
        assertThat(bees.isShowFacebook()).isFalse();
    }

    @Test
    void blankFieldsClearTheSettings() throws Exception {
        bees.setFacebookUrl("https://www.facebook.com/savethebees");
        bees.setCuratorFeedId("abc-123");

        mvc.perform(post("/dashboard/social").with(asCharity())
                        .param("facebookUrl", "").param("curatorFeedId", " ").param("showFacebook", "true"))
                .andExpect(status().is3xxRedirection());

        assertThat(bees.getFacebookUrl()).isNull();
        assertThat(bees.getCuratorFeedId()).isNull();
        assertThat(bees.isShowFacebook()).isTrue();
    }

    @Test
    void rejectsALinkThatIsNotAFacebookPage() throws Exception {
        mvc.perform(post("/dashboard/social").with(asCharity())
                        .param("facebookUrl", "https://example.com/bees").param("showFacebook", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard#social"))
                .andExpect(flash().attribute("socialError", CharityDashboardController.INVALID_FACEBOOK_URL));

        verify(charityRepository, never()).save(any());
    }

    @Test
    void rejectsAnInvalidCuratorFeedId() throws Exception {
        mvc.perform(post("/dashboard/social").with(asCharity())
                        .param("curatorFeedId", "<script>"))
                .andExpect(flash().attribute("socialError", CharityDashboardController.INVALID_CURATOR_FEED_ID));

        verify(charityRepository, never()).save(any());
    }

    @Test
    void userAccountsCannotChangeSocialSettings() throws Exception {
        mvc.perform(post("/dashboard/social").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER)))
                        .param("facebookUrl", "https://www.facebook.com/x"))
                .andExpect(status().isForbidden());

        verify(charityRepository, never()).save(any());
    }

    @Test
    void donationsShowTheDonorsMessage() throws Exception {
        Transaction withMessage = donation(alice, 2000);
        withMessage.setMessage("Save those bees!");
        when(transactionRepository.findByCharityIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                withMessage, donation(bob, 1250)));

        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Save those bees!<")));
    }

    @Test
    void anonymousDonationsHideTheDonorsName() throws Exception {
        Transaction anonymous = donation(alice, 2000);
        anonymous.setAnonymous(true);
        anonymous.setMessage("From a friend");
        when(transactionRepository.findByCharityIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                anonymous, donation(bob, 1250)));

        mvc.perform(get("/dashboard").with(asCharity()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Anonymous<")))
                .andExpect(content().string(containsString(">From a friend<")))
                .andExpect(content().string(containsString(">bob<")))
                .andExpect(content().string(not(containsString("alice"))));
    }

    @Test
    void dashboardRowOfAnAnonymousDonationCarriesNoUsername() {
        Transaction anonymous = donation(alice, 2000);
        anonymous.setAnonymous(true);

        CharityDashboardController.DashboardDonation row = CharityDashboardController.DashboardDonation.from(anonymous);

        org.assertj.core.api.Assertions.assertThat(row.username()).isNull();
        org.assertj.core.api.Assertions.assertThat(row.anonymous()).isTrue();
    }
}
