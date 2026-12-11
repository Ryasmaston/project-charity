package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class AccountControllerWebTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CharityRepository charityRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private CharityCommissionClient charityCommission;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);

    @Test
    void afterLoginRedirectsToHomePage() throws Exception {
        mvc.perform(get("/api/account/after-login").with(oidcLogin()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void chooseTypeListsOptions() throws Exception {
        mvc.perform(get("/api/account/choose-type").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.options[0]").value("USER"))
                .andExpect(jsonPath("$.options[1]").value("CHARITY"));
    }

    @Test
    void choosingUserCreatesAccountAndSwapsPendingRoleForUserRole() throws Exception {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roleResolver.roleFor("auth0|new")).thenReturn(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/api/account/type").session(session)
                        .with(oidcLogin()
                                .idToken(t -> t.subject("auth0|new").claim("email", "new@example.com").claim("nickname", "newbie"))
                                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"USER\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/users/me"))
                .andExpect(jsonPath("$.username").value("newbie"))
                .andExpect(jsonPath("$.balancePence").value(1000));

        SecurityContext saved = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(saved.getAuthentication().getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains(AccountRoleResolver.ROLE_USER)
                .doesNotContain(AccountRoleResolver.ROLE_PENDING);
    }

    @Test
    void choosingCharityCreatesCharityAndSwapsPendingRoleForCharityRole() throws Exception {
        when(charityCommission.getCharityDetails(202918L)).thenReturn(Optional.of(
                CharityDetailsResponse.builder().registeredNumber(202918L).name("OXFAM").build()));
        when(charityRepository.save(any(Charity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roleResolver.roleFor("auth0|oxfam")).thenReturn(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY));
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/api/account/type").session(session)
                        .with(oidcLogin()
                                .idToken(t -> t.subject("auth0|oxfam"))
                                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHARITY\", \"charityNumber\": 202918}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/charities/me"))
                .andExpect(jsonPath("$.name").value("OXFAM"))
                .andExpect(jsonPath("$.charityNumber").value(202918))
                .andExpect(jsonPath("$.raisedPence").value(0));

        SecurityContext saved = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(saved.getAuthentication().getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains(AccountRoleResolver.ROLE_CHARITY)
                .doesNotContain(AccountRoleResolver.ROLE_PENDING);
        verify(userRepository, never()).save(any());
    }

    @Test
    void choosingCharityWithNonPositiveNumberReturns400() throws Exception {
        mvc.perform(post("/api/account/type")
                        .with(oidcLogin().idToken(t -> t.subject("auth0|oxfam")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHARITY\", \"charityNumber\": 0}"))
                .andExpect(status().isBadRequest());

        verify(charityRepository, never()).save(any());
    }

    @Test
    void choosingTypeWhenAccountExistsReturns409() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        mvc.perform(post("/api/account/type")
                        .with(oidcLogin().idToken(t -> t.subject("auth0|alice")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"USER\"}"))
                .andExpect(status().isConflict());

        verify(userRepository, never()).save(any());
    }

    @Test
    void missingTypeReturns400() throws Exception {
        mvc.perform(post("/api/account/type")
                        .with(oidcLogin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
