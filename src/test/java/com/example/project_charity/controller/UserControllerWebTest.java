package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class UserControllerWebTest {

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
    private Auth0ManagementClient auth0Client;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private UserService userService;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);

    // Logged in as alice, with the role the login gives a user account
    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @Test
    void unauthenticatedRequestRedirectsToLogin() throws Exception {
        mvc.perform(get("/api/users"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
    }

    @Test
    void logoutRedirectsToAuth0Logout() throws Exception {
        mvc.perform(post("/logout")
                        .with(oidcLogin()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("https://test.auth0.example/v2/logout?client_id=test-client-id&returnTo=http://localhost"));
    }

    @Test
    void getAllUsersReturnsJson() throws Exception {
        when(userRepository.findAll()).thenReturn(List.of(alice));

        mvc.perform(get("/api/users").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].username").value("alice"))
                .andExpect(jsonPath("$[0].email").value("alice@example.com"))
                .andExpect(jsonPath("$[0].points").value(1000));
    }

    @Test
    void getUnknownUserReturns404() throws Exception {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/users/99").with(oidcLogin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void meReturnsLoggedInUser() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        mvc.perform(get("/api/users/me").with(oidcLogin().idToken(t -> t.subject("auth0|alice"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
    }

    @Test
    void addPointsTopsUpOwnBalance() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(userService.addPoints(1L, 250))
                .thenReturn(new User(1L, "auth0|alice", "alice", "alice@example.com", 1250));

        mvc.perform(post("/api/users/me/points").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 250}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points").value(1250));
    }

    @Test
    void addPointsWithInvalidAmountReturns400() throws Exception {
        for (String body : List.of("{\"amount\": 0}", "{\"amount\": -5}", "{}", "{\"amount\": 10001}")) {
            mvc.perform(post("/api/users/me/points").with(asAlice())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        verify(userService, never()).addPoints(any(), anyInt());
    }

    @Test
    void addPointsWithoutUserRoleReturns403() throws Exception {
        mvc.perform(post("/api/users/me/points")
                        .with(oidcLogin()
                                .idToken(t -> t.subject("auth0|alice"))
                                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 250}"))
                .andExpect(status().isForbidden());

        verify(userService, never()).addPoints(any(), anyInt());
    }

    @Test
    void addPointsWithoutLocalAccountReturns404() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        mvc.perform(post("/api/users/me/points").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 250}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchUpdatesOwnUsername() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(patch("/api/users/1").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"alicia\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alicia"));
    }

    @Test
    void patchIgnoresPoints() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(patch("/api/users/1").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 999999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points").value(1000));
    }

    @Test
    void patchAnotherUsersAccountReturns403() throws Exception {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 50);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        mvc.perform(patch("/api/users/2").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"hacked\"}"))
                .andExpect(status().isForbidden());

        verify(userRepository, never()).save(any());
    }

    @Test
    void patchWithoutUserRoleReturns403() throws Exception {
        mvc.perform(patch("/api/users/1")
                        .with(oidcLogin()
                                .idToken(t -> t.subject("auth0|alice"))
                                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"alicia\"}"))
                .andExpect(status().isForbidden());

        verify(userRepository, never()).findById(any());
    }

    @Test
    void patchWithInvalidEmailReturns400() throws Exception {
        mvc.perform(patch("/api/users/1").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"not-an-email\"}"))
                .andExpect(status().isBadRequest());

        verify(userRepository, never()).save(any());
    }

    @Test
    void patchWithTooLongUsernameReturns400() throws Exception {
        mvc.perform(patch("/api/users/1").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"" + "x".repeat(51) + "\"}"))
                .andExpect(status().isBadRequest());

        verify(userRepository, never()).save(any());
    }

    @Test
    void patchWithTakenUsernameReturns409() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByUsername("bob")).thenReturn(true);

        mvc.perform(patch("/api/users/1").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"bob\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteReturns204() throws Exception {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        mvc.perform(delete("/api/users/1").with(asAlice()))
                .andExpect(status().isNoContent());

        verify(auth0Client).deleteUser("auth0|alice");
        verify(userRepository).delete(alice);
    }

    @Test
    void deleteAnotherUsersAccountReturns403() throws Exception {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 50);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        mvc.perform(delete("/api/users/2").with(asAlice()))
                .andExpect(status().isForbidden());

        verify(auth0Client, never()).deleteUser(any());
        verify(userRepository, never()).delete(any());
    }
}
