package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CharitiesController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
public class CharitiesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CharityRepository charityRepository;

    // Needed by NavModelAdvice (the shared header's balance badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static final String OXFAM_AUTH0_ID = "auth0|oxfam";

    // Charity 1 (Oxfam) belongs to the OXFAM_AUTH0_ID login; any other id belongs to someone else
    private Charity charity(Long id, String name, Integer raisedPence) {
        Charity charity = new Charity(id == 1L ? OXFAM_AUTH0_ID : "auth0|other" + id, name, raisedPence);
        charity.setId(id);
        return charity;
    }

    // Logged in as Oxfam's charity account
    private static OidcLoginRequestPostProcessor asOxfam() {
        return oidcLogin()
                .idToken(t -> t.subject(OXFAM_AUTH0_ID))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY));
    }

    // READ (all)

    @Test
    public void testGetAllCharitiesReturnsJsonList() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of(
                charity(1L, "Oxfam", 100),
                charity(2L, "Shelter", 250)));

        mockMvc.perform(get("/api/charities").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Oxfam"))
                .andExpect(jsonPath("$[1].name").value("Shelter"));
    }

    // READ (one)

    @Test
    public void testGetCharityReturnsCharity() throws Exception {
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity(1L, "Oxfam", 100)));

        mockMvc.perform(get("/api/charities/1").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Oxfam"))
                .andExpect(jsonPath("$.raisedPence").value(100));
    }

    @Test
    public void testGetCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/charities/99").with(oidcLogin()))
                .andExpect(status().isNotFound());
    }

    // READ (logged-in charity)

    @Test
    public void testMeReturnsLoggedInCharity() throws Exception {
        when(charityRepository.findByAuth0Id(OXFAM_AUTH0_ID)).thenReturn(Optional.of(charity(1L, "Oxfam", 100)));

        mockMvc.perform(get("/api/charities/me").with(asOxfam()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Oxfam"));
    }

    @Test
    public void testMeReturns404WhenLoginHasNoCharity() throws Exception {
        when(charityRepository.findByAuth0Id("auth0|nobody")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/charities/me").with(oidcLogin().idToken(t -> t.subject("auth0|nobody"))))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testUnauthenticatedRequestRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/api/charities"))
                .andExpect(status().is3xxRedirection());
    }

    // UPDATE

    @Test
    public void testUpdateAnotherCharityReturns403() throws Exception {
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity(2L, "Shelter", 250)));

        mockMvc.perform(patch("/api/charities/2").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Hacked\"}"))
                .andExpect(status().isForbidden());

        verify(charityRepository, never()).save(any());
    }

    @Test
    public void testUpdateCharityAsUserAccountReturns403() throws Exception {
        mockMvc.perform(patch("/api/charities/1")
                        .with(oidcLogin()
                                .idToken(t -> t.subject(OXFAM_AUTH0_ID))
                                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Hacked\"}"))
                .andExpect(status().isForbidden());

        verify(charityRepository, never()).findById(any());
    }

    @Test
    public void testUpdateCharityChangesName() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        when(charityRepository.existsByName("Oxfam GB")).thenReturn(false);
        when(charityRepository.save(any(Charity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(patch("/api/charities/1").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Oxfam GB\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Oxfam GB"));

        verify(charityRepository).save(charity);
    }

    @Test
    public void testUpdateCharityIgnoresRaisedPence() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        when(charityRepository.save(any(Charity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(patch("/api/charities/1").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"raisedPence\": 999999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.raisedPence").value(100));
    }

    @Test
    public void testUpdateCharityReturns409WhenNameTaken() throws Exception {
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity(1L, "Oxfam", 100)));
        when(charityRepository.existsByName("Shelter")).thenReturn(true);

        mockMvc.perform(patch("/api/charities/1").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Shelter\"}"))
                .andExpect(status().isConflict());

        verify(charityRepository, never()).save(any());
    }

    @Test
    public void testUpdateCharityReturns400WhenNameTooLong() throws Exception {
        String longName = "a".repeat(51);

        mockMvc.perform(patch("/api/charities/1").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + longName + "\"}"))
                .andExpect(status().isBadRequest());

        verify(charityRepository, never()).save(any());
    }

    @Test
    public void testUpdateCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/charities/99").with(asOxfam())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Anything\"}"))
                .andExpect(status().isNotFound());
    }

    // DELETE

    @Test
    public void testDeleteAnotherCharityReturns403() throws Exception {
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity(2L, "Shelter", 250)));

        mockMvc.perform(delete("/api/charities/2").with(asOxfam()))
                .andExpect(status().isForbidden());

        verify(charityRepository, never()).delete(any());
    }

    @Test
    public void testDeleteCharityRemovesCharity() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));

        mockMvc.perform(delete("/api/charities/1").with(asOxfam()))
                .andExpect(status().isNoContent());

        verify(charityRepository).delete(charity);
    }

    @Test
    public void testDeleteCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(delete("/api/charities/99").with(asOxfam()))
                .andExpect(status().isNotFound());

        verify(charityRepository, never()).delete(any());
    }

    @Test
    public void testDeleteCharityReturns409WhenItHasTransactions() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        doThrow(new DataIntegrityViolationException("foreign key"))
                .when(charityRepository).delete(charity);

        mockMvc.perform(delete("/api/charities/1").with(asOxfam()))
                .andExpect(status().isConflict());
    }
}