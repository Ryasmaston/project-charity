package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CharityNotFoundException;
import com.example.project_charity.service.SavedCharityService;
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

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SavedCharityController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class SavedCharityControllerWebTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SavedCharityService savedCharityService;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    private static OidcLoginRequestPostProcessor asCharity() {
        return oidcLogin().authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 0)));
    }

    @Test
    void listsSavedCharitiesWithoutAuth0Ids() throws Exception {
        Charity oxfam = new Charity("auth0|oxfam", "Oxfam", 202918L, 1250);
        oxfam.setId(7L);
        Charity demo = new Charity(null, "Demo Charity", null);
        demo.setId(8L);
        when(savedCharityService.savedCharities(1L)).thenReturn(List.of(oxfam, demo));

        mvc.perform(get("/api/users/me/saved-charities").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].name").value("Oxfam"))
                .andExpect(jsonPath("$[0].charityNumber").value(202918))
                .andExpect(jsonPath("$[0].raisedPence").value(1250))
                .andExpect(jsonPath("$[1].charityNumber").isEmpty())
                .andExpect(jsonPath("$[1].raisedPence").value(0))
                .andExpect(jsonPath("$[1].initials").value("DC"))
                .andExpect(jsonPath("$..auth0Id").doesNotExist());
    }

    @Test
    void putSavesTheCharity() throws Exception {
        mvc.perform(put("/api/users/me/saved-charities/7").with(asAlice()))
                .andExpect(status().isNoContent());

        verify(savedCharityService).save(1L, 7L);
    }

    @Test
    void savingAnUnknownCharityIs404() throws Exception {
        doThrow(new CharityNotFoundException("Charity not found")).when(savedCharityService).save(1L, 99L);

        mvc.perform(put("/api/users/me/saved-charities/99").with(asAlice()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Charity not found"));
    }

    @Test
    void deleteUnsavesTheCharity() throws Exception {
        mvc.perform(delete("/api/users/me/saved-charities/7").with(asAlice()))
                .andExpect(status().isNoContent());

        verify(savedCharityService).unsave(1L, 7L);
    }

    @Test
    void charityAccountsCannotSaveCharities() throws Exception {
        mvc.perform(put("/api/users/me/saved-charities/7").with(asCharity()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/me/saved-charities/7").with(asCharity()))
                .andExpect(status().isForbidden());

        verify(savedCharityService, never()).save(anyLong(), anyLong());
        verify(savedCharityService, never()).unsave(anyLong(), anyLong());
    }

    @Test
    void accountWithNoLocalUserIs404() throws Exception {
        mvc.perform(get("/api/users/me/saved-charities").with(oidcLogin()
                        .idToken(t -> t.subject("auth0|nobody"))
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING))))
                .andExpect(status().isNotFound());
    }
}
