package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
import com.example.project_charity.service.CharityLogoService;
import com.example.project_charity.service.CharitySocialService;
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

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;

// The "Schedule donations" and "Save" buttons on a charity's page. With security on (unlike CharitiesPageControllerTest),
// so the shared header's navUser is set from the logged-in account.
@WebMvcTest(CharitiesPageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class CharityPageScheduleButtonWebTest {

    private static final CharityProfile OXFAM = CharityProfile.builder().registeredNumber(202918).name("OXFAM").build();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CharityRepository charityRepository;
    @MockitoBean
    private CharityProfileService charityProfileService;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;
    @MockitoBean
    private SavedCharityService savedCharityService;
    @MockitoBean
    private CharitySocialService charitySocialService;
    @MockitoBean
    private CharityLogoService charityLogoService;

    private static OidcLoginRequestPostProcessor as(String role) {
        return oidcLogin().authorities(new SimpleGrantedAuthority(role));
    }

    @BeforeEach
    void setUp() {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
    }

    // Found by its registered number; the link uses the charity's id on Project Charity
    @Test
    void charityOnProjectCharityHasAScheduleButtonForUsers() throws Exception {
        Charity joined = new Charity(null, "Oxfam", 202918L, 0);
        joined.setId(3L);
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(joined));

        mvc.perform(get("/charities/202918").with(as(AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("platformCharityId", 3L))
                .andExpect(content().string(containsString("href=\"/profile?schedule=charity:3#schedules\"")));

        // Charity accounts have no schedules
        mvc.perform(get("/charities/202918").with(as(AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(not(containsString("Schedule donations"))));
    }

    @Test
    void charityNotOnProjectCharityHasNoScheduleButton() throws Exception {
        mvc.perform(get("/charities/202918").with(as(AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("platformCharityId", (Object) null))
                .andExpect(content().string(not(containsString("Schedule donations"))));
    }

    private void oxfamIsOnProjectCharity() {
        Charity joined = new Charity(null, "Oxfam", 202918L, 0);
        joined.setId(3L);
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(joined));
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 0)));
    }

    private static OidcLoginRequestPostProcessor asAlice() {
        return as(AccountRoleResolver.ROLE_USER).idToken(t -> t.subject("auth0|alice"));
    }

    @Test
    void usersCanSaveACharityOnProjectCharity() throws Exception {
        oxfamIsOnProjectCharity();

        mvc.perform(get("/charities/202918").with(asAlice()))
                .andExpect(model().attribute("saved", false))
                .andExpect(content().string(containsString("id=\"save-charity\"")))
                .andExpect(content().string(containsString("data-charity-id=\"3\"")))
                .andExpect(content().string(containsString("aria-pressed=\"false\"")))
                .andExpect(content().string(containsString("☆ Save")));
    }

    @Test
    void anAlreadySavedCharityShowsAsSaved() throws Exception {
        oxfamIsOnProjectCharity();
        when(savedCharityService.isSaved(1L, 3L)).thenReturn(true);

        mvc.perform(get("/charities/202918").with(asAlice()))
                .andExpect(model().attribute("saved", true))
                .andExpect(content().string(containsString("aria-pressed=\"true\"")))
                .andExpect(content().string(containsString("★ Saved")));
    }

    @Test
    void charityAccountsAndCharitiesNotOnProjectCharityHaveNoSaveButton() throws Exception {
        mvc.perform(get("/charities/202918").with(asAlice()))
                .andExpect(content().string(not(containsString("save-charity"))));

        oxfamIsOnProjectCharity();
        mvc.perform(get("/charities/202918").with(as(AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(content().string(not(containsString("save-charity"))));
    }
}
