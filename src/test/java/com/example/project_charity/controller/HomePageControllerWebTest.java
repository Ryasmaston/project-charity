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

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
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

    // The points badge's classes when it's hidden (nothing else in the header is hidden)
    private static final String HIDDEN_BADGE = "class=\"rounded-full bg-emerald-50 px-3 py-1 font-medium text-emerald-700 tabular-nums hidden\"";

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

    @Test
    void headerShowsAUsersPoints() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 12500)));

        mvc.perform(get("/").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("navPoints", 12500))
                .andExpect(content().string(containsString(">12,500 pts</span>")))
                .andExpect(content().string(not(containsString(HIDDEN_BADGE))));
    }

    // The badge stays in the page, hidden, so the home page's JS can still find it
    @Test
    void headerHidesTheBadgeForCharityAccountsWithoutLookingThemUp() throws Exception {
        mvc.perform(get("/").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(model().attribute("navPoints", (Object) null))
                .andExpect(content().string(containsString(HIDDEN_BADGE)));
        verify(userRepository, never()).findByAuth0Id(any());
    }

    @Test
    void headerHidesTheBadgeForPendingAccounts() throws Exception {
        mvc.perform(get("/").with(as("auth0|pending", AccountRoleResolver.ROLE_PENDING)))
                .andExpect(content().string(containsString(HIDDEN_BADGE)));
        verify(userRepository, never()).findByAuth0Id(any());
    }

    @Test
    void homePageNeedsLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
    }
}
