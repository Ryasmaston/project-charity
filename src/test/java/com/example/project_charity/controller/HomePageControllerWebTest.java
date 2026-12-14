package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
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

    private static final String PROFILE_LINK = "<a href=\"/profile\" class=\"text-stone-500 hover:text-stone-900\">Profile</a>";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void homePageRendersWithHomeMarkedAsTheCurrentPage() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(status().isOk())
                .andExpect(view().name("index"))
                .andExpect(content().string(containsString("<a href=\"/\" class=\"font-medium text-stone-900\" aria-current=\"page\">Home</a>")))
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"text-stone-500 hover:text-stone-900\">Pies</a>")));
    }

    // The badge links to the top-up form, and shows on every page (Home included) so the links beside it never move
    @Test
    void headerGivesAUserTheProfileLinkAndABalanceBadgeInPoundsThatLinksToTopUp() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 12500)));

        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("navUser", true))
                .andExpect(model().attribute("navBalancePence", 12500))
                .andExpect(content().string(containsString(PROFILE_LINK)))
                .andExpect(content().string(containsString("href=\"/profile#top-up\"")))
                .andExpect(content().string(containsString(">£125.00</span>")))
                .andExpect(content().string(containsString("<span class=\"sr-only\">, top up</span>")));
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

    @Test
    void headerHasNoProfileLinkForPendingAccounts() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(content().string(not(containsString(PROFILE_LINK))));
        verify(userRepository, never()).findByAuth0Id(any());
    }

    // The random charity button moved here from the old charities list page
    @Test
    void homePageHasRandomCharityButton() throws Exception {
        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(containsString("href=\"/charities/random\"")))
                .andExpect(content().string(containsString("Show me a random charity")));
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

    // Charity search lives in the header now, and the charities list page is gone
    @Test
    void headerHasCharitySearchAndNoCharitiesLink() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(content().string(containsString("id=\"nav-search\"")))
                .andExpect(content().string(containsString("id=\"nav-search-results\"")))
                .andExpect(content().string(containsString("src=\"/js/nav-search.js\"")))
                .andExpect(content().string(not(containsString("href=\"/charities\""))));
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

    @Test
    void homePageNeedsLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
    }
}
