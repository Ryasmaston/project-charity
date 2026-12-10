package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharitySearchResult;
import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CharityProfileService;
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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The nav bar's charity search
@WebMvcTest(CharitySearchController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class CharitySearchControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CharityProfileService charityProfileService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor user() {
        return oidcLogin().idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @Test
    void returnsMatchesAsNumberAndName() throws Exception {
        when(charityProfileService.searchClassic("ofxam"))
                .thenReturn(List.of(new CharitySearchResult(202918L, 0, "OXFAM", "R")));

        mvc.perform(get("/api/charities/search").param("q", "ofxam").with(user()))
                .andExpect(status().isOk())
                .andExpect(content().json("[{\"registeredNumber\":202918,\"name\":\"OXFAM\"}]", true));
    }

    @Test
    void returnsAnEmptyListWhenNothingMatches() throws Exception {
        when(charityProfileService.searchClassic("zzz")).thenReturn(List.of());

        mvc.perform(get("/api/charities/search").param("q", "zzz").with(user()))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void blankOrMissingQueryDoesNotSearch() throws Exception {
        mvc.perform(get("/api/charities/search").param("q", "  ").with(user()))
                .andExpect(content().json("[]"));
        mvc.perform(get("/api/charities/search").with(user()))
                .andExpect(content().json("[]"));
        verify(charityProfileService, never()).searchClassic(anyString());
    }

    @Test
    void commissionOutageIs503() throws Exception {
        when(charityProfileService.searchClassic("oxfam"))
                .thenThrow(new CharityCommissionUnavailableException("down", null));

        mvc.perform(get("/api/charities/search").param("q", "oxfam").with(user()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get("/api/charities/search").param("q", "oxfam"))
                .andExpect(status().is3xxRedirection());
        verify(charityProfileService, never()).searchClassic(anyString());
    }
}
