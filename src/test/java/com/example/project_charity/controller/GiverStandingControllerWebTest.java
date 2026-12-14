package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.GiverTier;
import com.example.project_charity.service.GiverTierThresholds;
import org.junit.jupiter.api.BeforeEach;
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

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(GiverStandingController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class, GiverTierThresholds.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class GiverStandingControllerWebTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin().idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(7L, "auth0|alice", "alice", "alice@example.com", 1000)));
    }

    @Test
    void returnsTheStepsBelowBronze() throws Exception {
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("SAVED_CHARITY"));
        when(userRepository.totalGivenPence(7L)).thenReturn(250L);

        mvc.perform(get("/api/users/me/standing").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("NONE"))
                .andExpect(jsonPath("$.tierLabel").doesNotExist())
                .andExpect(jsonPath("$.tagline").doesNotExist())
                .andExpect(jsonPath("$.progress").value("2 of 4 steps to Bronze"))
                .andExpect(jsonPath("$.badgeTooltip").value("2 steps to Bronze"))
                .andExpect(jsonPath("$.stepsDone").value(2))
                .andExpect(jsonPath("$.steps[0].step").value("CHOOSE_CAUSES"))
                .andExpect(jsonPath("$.steps[0].href").value("/profile#causes"))
                .andExpect(jsonPath("$.steps[0].done").value(false))
                .andExpect(jsonPath("$.steps[0].description")
                        .value("Tell us what you care about, so Discover can suggest charities for you."))
                .andExpect(jsonPath("$.steps[1].href").value("/discover"))
                .andExpect(jsonPath("$.steps[1].done").value(true))
                .andExpect(jsonPath("$.steps[2].label").value("Make a donation"))
                .andExpect(jsonPath("$.steps[2].done").value(true));
    }

    @Test
    void returnsTheTierOnceReached() throws Exception {
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("CHOSE_CAUSES", "SAVED_CHARITY", "MADE_PIE"));
        when(userRepository.totalGivenPence(7L)).thenReturn(250L);

        mvc.perform(get("/api/users/me/standing").with(asAlice()))
                .andExpect(jsonPath("$.tier").value("BRONZE"))
                .andExpect(jsonPath("$.tierLabel").value("Bronze giver"))
                .andExpect(jsonPath("$.tagline").value(GiverTier.BRONZE.getTagline()))
                .andExpect(jsonPath("$.cssClass").value("tier-bronze"))
                .andExpect(jsonPath("$.progress").value("£247.50 and a scheduled donation to Silver"));
    }

    @Test
    void unknownLocalUserIs404() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        mvc.perform(get("/api/users/me/standing").with(asAlice()))
                .andExpect(status().isNotFound());
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get("/api/users/me/standing"))
                .andExpect(status().is3xxRedirection());
    }
}
