package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpClientErrorException;

import java.util.Optional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountPageController.class)
@Import({SecurityConfig.class, AccountPageControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class AccountPageControllerWebTest {

    @TestConfiguration
    static class TestOAuthConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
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
    private Auth0ManagementClient auth0Client;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor as(String sub, String role) {
        return oidcLogin().idToken(t -> t.subject(sub)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void showsTheCharitysEmailFromAuth0WithBothForms() throws Exception {
        when(auth0Client.getEmail("auth0|charity")).thenReturn("charity@example.com");

        mvc.perform(get("/account").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("charity@example.com")))
                .andExpect(content().string(containsString("action=\"/account/email\"")))
                .andExpect(content().string(containsString("action=\"/account/password\"")));
    }

    @Test
    void changingAUsersEmailUpdatesAuth0AndTheUsersTable() throws Exception {
        User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 0);
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        mvc.perform(post("/account/email").param("email", "new@example.com")
                        .with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attributeExists("message"));

        verify(auth0Client).updateEmail("auth0|alice", "new@example.com");
        verify(userRepository).save(alice);
        assertThat(alice.getEmail()).isEqualTo("new@example.com");
    }

    @Test
    void declaringAndWithdrawingGiftAid() throws Exception {
        User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 0);
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        mvc.perform(post("/account/gift-aid").param("declared", "true")
                        .with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"));
        assertThat(alice.getGiftAidDeclaredAt()).isEqualTo(Instant.parse("2026-12-10T12:00:00Z"));

        mvc.perform(post("/account/gift-aid").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"));
        assertThat(alice.getGiftAidDeclaredAt()).isNull();
    }

    @Test
    void changingAUsernameSavesItLocallyWithoutCallingAuth0() throws Exception {
        User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 0);
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        mvc.perform(post("/account/username").param("username", "alicia")
                        .with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("message", "Username updated"));

        assertThat(alice.getUsername()).isEqualTo("alicia");
        verify(userRepository).save(alice);
        verify(auth0Client, never()).updateUsername(anyString(), anyString());
    }

    @Test
    void mismatchedPasswordsAreNotSentToAuth0() throws Exception {
        mvc.perform(post("/account/password").param("password", "Longpass1!").param("confirmPassword", "Different1!")
                        .with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("error", "The passwords don't match."));

        verify(auth0Client, never()).updatePassword(anyString(), anyString());
    }

    @Test
    void aPasswordAuth0RejectsShowsAFriendlyError() throws Exception {
        doThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "PasswordStrengthError"))
                .when(auth0Client).updatePassword(any(), any());

        mvc.perform(post("/account/password").param("password", "weakweak").param("confirmPassword", "weakweak")
                        .with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("error", containsString("wasn't accepted")));
    }

    @Test
    void socialLoginsGetNoFormsAndCannotChangeTheirLogin() throws Exception {
        OidcLoginRequestPostProcessor google = as("google-oauth2|123", AccountRoleResolver.ROLE_USER);

        mvc.perform(get("/account").with(google))
                .andExpect(content().string(not(containsString("action=\"/account/password\""))))
                .andExpect(content().string(containsString("social account")));
        mvc.perform(post("/account/password").param("password", "Longpass1!").param("confirmPassword", "Longpass1!")
                        .with(google))
                .andExpect(status().isForbidden());

        verify(auth0Client, never()).updatePassword(anyString(), anyString());
    }
}
