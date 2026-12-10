package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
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

// The "Schedule donations" button on a charity's page. With security on (unlike CharitiesPageControllerTest),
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
}
