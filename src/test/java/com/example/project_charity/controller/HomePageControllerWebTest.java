package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.market.CharityMarketSummary;
import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.UserPreferences;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

// The home page, and the shared site header (templates/fragments/nav.html) that every page uses
@WebMvcTest(HomePageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class HomePageControllerWebTest {

    private static final String PROFILE_LINK = "<a href=\"/profile\" class=\"block rounded-md px-3 py-2 text-stone-600 hover:bg-stone-100 hover:text-stone-900\">Profile</a>";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private MarketIndexService marketIndexService;

    @MockitoBean
    private CategoryPreferenceService categoryPreferenceService;

    @MockitoBean
    private SavedCharityService savedCharityService;

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void homePageRendersWithHomeMarkedAsTheCurrentPage() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(view().name("index"))
                .andExpect(content().string(containsString("<a href=\"/\" class=\"font-medium text-stone-900\" aria-current=\"page\">Home</a>")))
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"text-stone-500 hover:text-stone-900\">Pies</a>")));
    }

    // The balance shows in the account menu button on every page (Home included)
    @Test
    void headerGivesAUserTheProfileLinkAndABalanceBadgeInPoundsThatLinksToTopUp() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 12500)));

        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("navUser", true))
                .andExpect(model().attribute("navBalancePence", 12500))
                .andExpect(content().string(containsString(PROFILE_LINK)))
                .andExpect(content().string(containsString(">£125.00</span>")))
                .andExpect(content().string(containsString("<span class=\"sr-only\">, account menu</span>")));
    }

    // Charity and pending accounts have no profile page or money to spend
    @Test
    void headerHasNoProfileLinkForCharityAccountsAndDoesNotLookThemUp() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(model().attribute("navUser", false))
                .andExpect(model().attribute("navBalancePence", (Object) null))
                .andExpect(content().string(not(containsString(PROFILE_LINK))))
                .andExpect(content().string(not(containsString("id=\"nav-balance\""))));
        verify(userRepository, never()).findByAuth0Id(any());
    }

    // Pending accounts are choosing an account type: the question fills the screen, with no header to wander off by
    @Test
    void pendingAccountsSeeOnlyTheAccountTypeQuestion() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(model().attribute("navPending", true))
                .andExpect(content().string(containsString("<main class=\"setup-main setup-home\">")))
                .andExpect(content().string(not(containsString("<header"))))
                .andExpect(content().string(not(containsString("<footer"))))
                .andExpect(content().string(not(containsString(">Discover</a>"))))
                .andExpect(content().string(not(containsString("id=\"nav-search\""))))
                .andExpect(content().string(not(containsString(PROFILE_LINK))));
        verify(userRepository, never()).findByAuth0Id(any());
    }

    // The random charity link lives in the Recommended charities intro
    @Test
    void homePageHasRandomCharityLink() throws Exception {
        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(containsString("href=\"/charities/random\"")))
                .andExpect(content().string(containsString("find a random charity")));
    }

    @Test
    void homePageShowsTheMessageWhenNoRandomCharityCouldBeFound() throws Exception {
        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER))
                        .flashAttr("message", CharitiesPageController.NO_RANDOM_CHARITY))
                .andExpect(content().string(containsString("We couldn&#39;t pick a random charity just now.")));
    }

    // After a new user saves their causes on the welcome page: a green notice, not the amber warning style
    @Test
    void homePageShowsTheWelcomeNotice() throws Exception {
        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER))
                        .flashAttr("notice", ProfilePageController.WELCOME_SAVED))
                .andExpect(content().string(containsString("Thanks! We&#39;ll use these to suggest charities for you.")))
                .andExpect(content().string(containsString("border-emerald-200 bg-emerald-50")));
    }

    // A new user goes on to the welcome page after choosing "I want to donate"
    @Test
    void choosingToDonateLeadsToTheWelcomePage() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(content().string(containsString("location.assign('/welcome')")));
    }

    @Test
    void homePageHasNoMessageByDefault() throws Exception {
        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(not(containsString("role=\"status\""))));
    }

    // A pending account can't reach other pages by URL before choosing a type, but the APIs onboarding uses still work
    @Test
    void pendingAccountsAreSentHomeFromOtherPages() throws Exception {
        mvc.perform(get("/discover").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(redirectedUrl("/"));
        mvc.perform(get("/profile").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(redirectedUrl("/"));
        mvc.perform(get("/api/account/choose-type").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(status().is(not(302)));
    }

    // Charity search lives in the header now, and the charities list page is gone
    @Test
    void headerHasCharitySearchAndNoCharitiesLink() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(containsString("id=\"nav-search\"")))
                .andExpect(content().string(containsString("id=\"nav-search-results\"")))
                .andExpect(content().string(containsString("src=\"/js/nav-search.js\"")))
                .andExpect(content().string(not(containsString("href=\"/charities\""))));
    }

    // The Slice logo is the home link, in place of the old "PC" square
    @Test
    void headerHomeLinkIsTheSliceLogo() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(stringContainsInOrder(
                        "<a href=\"/\" class=\"flex flex-1 items-center justify-center\">",
                        "<img src=\"/images/slice-logo.png\" alt=\"Slice\"",
                        "</a>")))
                .andExpect(content().string(not(containsString(">PC</span>"))));
    }

    // Getting started (docs/specs/giver-tiers.md): users below Bronze see the steps, those still to do first
    @Test
    void userBelowBronzeSeesTheGettingStartedStepsStillToDoFirst() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        when(userRepository.milestoneNames(1L)).thenReturn(List.of("CHOSE_CAUSES", "MADE_PIE"));

        String html = mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(containsString("<section id=\"getting-started\"")))
                .andExpect(content().string(containsString("2 of 4 done")))
                .andExpect(content().string(containsString("aria-valuemax=\"4\" aria-valuenow=\"2\"")))
                .andExpect(content().string(containsString("style=\"width: 50%\"")))
                // Steps to do link to where they're done, with a line saying how; Discover for finding charities
                .andExpect(content().string(matchesPattern(
                        "(?s).*<a href=\"/discover\"\\s+class=\"[^\"]*\">Save a charity</a>\\s*"
                                + "<p class=\"text-stone-500\">Find one you like on Discover and press Save.</p>.*")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<a href=\"/discover\"\\s+class=\"[^\"]*\">Make a donation</a>.*")))
                // Done steps are just crossed through, without the description
                .andExpect(content().string(not(containsString("Tell us what you care about"))))
                .andExpect(content().string(containsString("<span>Choose your causes</span><span class=\"sr-only\">, done</span>")))
                .andReturn().getResponse().getContentAsString();

        assertThat(html.indexOf("data-step=\"SAVE_CHARITY\"")).isLessThan(html.indexOf("data-step=\"MAKE_DONATION\""));
        assertThat(html.indexOf("data-step=\"MAKE_DONATION\"")).isLessThan(html.indexOf("data-step=\"CHOOSE_CAUSES\""));
        assertThat(html.indexOf("data-step=\"CHOOSE_CAUSES\"")).isLessThan(html.indexOf("data-step=\"MAKE_PIE\""));
    }

    @Test
    void bronzeUsersDoNotSeeGettingStarted() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        when(userRepository.milestoneNames(1L)).thenReturn(List.of("CHOSE_CAUSES", "SAVED_CHARITY", "MADE_PIE"));
        when(userRepository.totalGivenPence(1L)).thenReturn(500L);

        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(not(containsString("id=\"getting-started\""))))
                .andExpect(content().string(containsString("tier-bronze")));
    }

    @Test
    void charityAndPendingAccountsDoNotSeeGettingStarted() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(not(containsString("id=\"getting-started\""))));
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(content().string(not(containsString("id=\"getting-started\""))));
    }

    // The shared footer (templates/fragments/footer.html) that every page with the header uses
    @Test
    void pageHasTheSharedFooter() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<footer[^>]*>.*A Makers Bootcamp project from Aaron, Ryan, Sam and Scott\\..*</footer>.*")));
    }

    @Test
    void homePageNeedsLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
    }

    // --- Recommended charities ---

    private static final String RECOMMENDED = ">Recommended charities</h2>";

    /** A charity in a market list, with one cause (Environment) and one area; charityId is its charities.id. */
    private static CharityMarketSummary summary(long number, String name, Long charityId) {
        return new CharityMarketSummary(number, name, "10k-25k", 20_000L, 18_000L, null,
                List.of(CharityCategory.ENVIRONMENT), List.of(),
                List.of(new OperatingArea("Bristol City", OperatingArea.Kind.LOCAL_AUTHORITY, "England")),
                true, true, charityId, Instant.parse("2026-12-10T03:00:00Z"), List.of());
    }

    private void givenAliceWithCauses() {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        when(categoryPreferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(CharityCategory.ENVIRONMENT), Set.of(), Set.of()));
    }

    private void givenList(String id, boolean needsPreferences, CharityMarketSummary... charities) {
        when(marketIndexService.getIndex(eq(id), anyInt(), any())).thenReturn(Optional.of(
                new IndexResult(id, id, "A list.", id.equals("for-you"), needsPreferences, List.of(charities))));
    }

    private String homeAs(OidcLoginRequestPostProcessor login) throws Exception {
        return mvc.perform(get("/").with(login)).andReturn().getResponse().getContentAsString();
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    @Test
    void recommendedShowsTheFirstThreeForYouCharitiesBetweenSavedAndDonations() throws Exception {
        givenAliceWithCauses();
        givenList("for-you", false, summary(1L, "FIRST CHARITY", 11L), summary(2L, "SECOND CHARITY", 12L),
                summary(3L, "THIRD CHARITY", 13L));
        Charity saved = new Charity();
        saved.setId(12L);
        when(savedCharityService.savedCharities(1L)).thenReturn(List.of(saved));

        String page = homeAs(as("auth0|alice", AccountRoleResolver.ROLE_USER));

        assertThat(page).containsSubsequence("id=\"charities-section\"", RECOMMENDED,
                "Picked from your preferences and refreshed daily.", "<a href=\"/discover\"", "Explore Discover",
                "aria-hidden=\"true\"><span>FC</span>", "href=\"/charities/1\"", "First Charity", ">Environment</li>", "Bristol City", "☆ Save",
                "aria-hidden=\"true\"><span>SC</span>", "href=\"/charities/2\"", "Second Charity", ">Environment</li>", "Bristol City", "★ Saved",
                "aria-hidden=\"true\"><span>TC</span>", "href=\"/charities/3\"", "Third Charity", ">Environment</li>", "Bristol City", "☆ Save",
                "id=\"activity-section\"");
        assertThat(count(page, "data-charity-id=")).isEqualTo(3);
        assertThat(page).contains("src=\"/js/save-charity.js\"");
        // Retries failed logo loads; in <head>, so it's listening before any logo can fail
        assertThat(page).containsSubsequence("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>");
        verify(marketIndexService).getIndex(eq("for-you"), eq(3), eq(Optional.of(
                new UserPreferences(Set.of(CharityCategory.ENVIRONMENT), Set.of(), Set.of()))));
    }

    @Test
    void recommendedTopsUpFromHiddenGemsWithoutDuplicates() throws Exception {
        givenAliceWithCauses();
        givenList("for-you", false, summary(1L, "FOR YOU CHARITY", 11L));
        givenList("hidden-gems", false, summary(1L, "FOR YOU CHARITY", 11L), summary(2L, "FIRST GEM", 12L),
                summary(3L, "SECOND GEM", 13L));

        String page = homeAs(as("auth0|alice", AccountRoleResolver.ROLE_USER));

        assertThat(page).containsSubsequence(RECOMMENDED, "For You Charity", "First Gem", "Second Gem");
        assertThat(count(page, "For You Charity")).isEqualTo(1);
        assertThat(count(page, "data-charity-id=")).isEqualTo(3);
    }

    // The user skipped the welcome page, so For You has no causes to go on
    @Test
    void recommendedAsksForCausesWhenTheUserHasNone() throws Exception {
        givenAliceWithCauses();
        when(categoryPreferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        givenList("for-you", true);

        String page = homeAs(as("auth0|alice", AccountRoleResolver.ROLE_USER));

        assertThat(page).containsPattern("<a href=\"/profile\"[^>]*>Tell us the causes you care about to get recommendations</a>");
        assertThat(page).doesNotContain("data-charity-id=");
    }

    // They can't save charities
    @ParameterizedTest
    @ValueSource(strings = {AccountRoleResolver.ROLE_CHARITY, AccountRoleResolver.ROLE_PENDING})
    void noRecommendationsForCharityOrPendingAccounts(String role) throws Exception {
        givenList("for-you", false, summary(1L, "FOR YOU CHARITY", 11L));

        String page = homeAs(as("auth0|other", role));

        assertThat(page).doesNotContain(RECOMMENDED, "id=\"recommended-section\"", "FOR YOU CHARITY",
                "src=\"/js/save-charity.js\"");
    }
}
