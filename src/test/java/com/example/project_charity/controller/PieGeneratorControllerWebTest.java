package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.InvalidPieException;
import com.example.project_charity.service.PieGeneratorService;
import com.example.project_charity.service.PieGeneratorService.DraftSlice;
import com.example.project_charity.service.PieGeneratorService.PieDraft;
import com.example.project_charity.service.PieGeneratorUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PieGeneratorController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class PieGeneratorControllerWebTest {

    private static final String BODY = """
            {"description": "I care about animal rescue and rehoming dogs"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PieGeneratorService pieGeneratorService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
    // The limit is per user and the controller outlives each test, so the limit test uses its own user
    private final User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 1000);

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(userRepository.findByAuth0Id("auth0|bob")).thenReturn(Optional.of(bob));
        when(pieGeneratorService.enabled()).thenReturn(true);
    }

    private static OidcLoginRequestPostProcessor as(String role) {
        return as("auth0|alice", role);
    }

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void returnsADraftForTheEditor() throws Exception {
        when(pieGeneratorService.generate(anyString())).thenReturn(new PieDraft("I care about animal rescue",
                List.of(new DraftSlice(10L, "Dogs Trust", 60, 1167663L, "Rehoming dogs across the UK.",
                                List.of("Animals"), 150_000_000L),
                        new DraftSlice(20L, "Cats Protection", 40, 203644L, null, List.of(), null))));

        mvc.perform(post("/api/users/me/pies/generate").with(as(AccountRoleResolver.ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("I care about animal rescue"))
                .andExpect(jsonPath("$.slices[0].charityId").value(10))
                .andExpect(jsonPath("$.slices[0].charityName").value("Dogs Trust"))
                .andExpect(jsonPath("$.slices[1].percentage").value(40))
                .andExpect(jsonPath("$.slices[0].charityNumber").value(1167663))
                .andExpect(jsonPath("$.slices[0].activities").value("Rehoming dogs across the UK."))
                .andExpect(jsonPath("$.slices[0].tags[0]").value("Animals"))
                .andExpect(jsonPath("$.slices[0].latestIncome").value(150_000_000));
    }

    @Test
    void onlyUserAccountsCanGenerate() throws Exception {
        mvc.perform(post("/api/users/me/pies/generate").with(as(AccountRoleResolver.ROLE_PENDING))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verify(pieGeneratorService, never()).generate(anyString());
    }

    @Test
    void isNotFoundWhenTurnedOff() throws Exception {
        when(pieGeneratorService.enabled()).thenReturn(false);

        mvc.perform(post("/api/users/me/pies/generate").with(as(AccountRoleResolver.ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void reportsNoMatchAs400AndAnOutageAs503WithAMessage() throws Exception {
        when(pieGeneratorService.generate(anyString())).thenThrow(new InvalidPieException("We couldn't find charities"));
        mvc.perform(post("/api/users/me/pies/generate").with(as(AccountRoleResolver.ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("We couldn't find charities"));

        doThrow(new PieGeneratorUnavailableException("down")).when(pieGeneratorService).generate(anyString());
        mvc.perform(post("/api/users/me/pies/generate").with(as(AccountRoleResolver.ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("down"));
    }

    @Test
    void limitsEachUserPerHour() throws Exception {
        when(pieGeneratorService.generate(anyString())).thenReturn(new PieDraft("x", List.of()));
        for (int i = 0; i < PieGeneratorController.HOURLY_LIMIT; i++) {
            mvc.perform(post("/api/users/me/pies/generate").with(as("auth0|bob", AccountRoleResolver.ROLE_USER))
                            .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/users/me/pies/generate").with(as("auth0|bob", AccountRoleResolver.ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").exists());
    }
}
