package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PublicPieSort;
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
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(PiesPageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class PiesPageControllerWebTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PieService pieService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
    private final User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 1000);

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(userRepository.findByAuth0Id("auth0|bob")).thenReturn(Optional.of(bob));
        when(pieService.copyCounts(any())).thenReturn(Map.of(5L, 2L));
    }

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void piesPageListsPopularPiesWithACopyButton() throws Exception {
        when(pieService.publicPies(PublicPieSort.POPULAR, PiesPageController.PAGE_LIMIT)).thenReturn(List.of(alicesPie()));

        mvc.perform(get("/pies").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(view().name("pies/index"))
                .andExpect(model().attribute("view", "popular"))
                .andExpect(content().string(containsString("Monthly &lt;giving&gt;"))) // names are escaped
                .andExpect(content().string(containsString("by <span>alice</span>")))
                .andExpect(content().string(containsString("copied 2 times")))
                .andExpect(content().string(containsString("data-percentage=\"60\"")))
                .andExpect(content().string(containsString("href=\"/?draft=pie:5\"")))
                .andExpect(content().string(not(containsString("alice@example.com"))))
                // the shared header: Pies is current, and other pages than Home and Profile show the points badge
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"font-medium text-stone-900\" aria-current=\"page\">Pies</a>")))
                .andExpect(content().string(containsString(">1,000 pts</span>")));
    }

    @Test
    void newTabAndUnknownTabs() throws Exception {
        mvc.perform(get("/pies").param("view", "new").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("view", "new"));
        verify(pieService).publicPies(PublicPieSort.NEW, PiesPageController.PAGE_LIMIT);

        mvc.perform(get("/pies").param("view", "bogus").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("view", "popular"));
    }

    @Test
    void theOwnerSeesTheirPieInsteadOfACopyButton() throws Exception {
        when(pieService.getPublicPie(5L)).thenReturn(alicesPie());

        mvc.perform(get("/pies/5").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(view().name("pies/show"))
                .andExpect(content().string(containsString("Your pie")))
                .andExpect(content().string(not(containsString("Copy to my pies"))));
    }

    @Test
    void charityAccountsCanLookButNotCopy() throws Exception {
        when(pieService.publicPies(any(), anyInt())).thenReturn(List.of(alicesPie()));

        mvc.perform(get("/pies").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("canCopy", false))
                .andExpect(content().string(not(containsString("Copy to my pies"))));
    }

    @Test
    void aPieThatIsNoLongerPublicShowsANotAvailablePage() throws Exception {
        when(pieService.getPublicPie(9L)).thenThrow(new PieNotFoundException("Pie not found: 9"));

        mvc.perform(get("/pies/9").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isNotFound())
                .andExpect(view().name("pies/not-found"))
                .andExpect(content().string(containsString("This pie isn")));
    }

    @Test
    void emptyListShowsAMessage() throws Exception {
        mvc.perform(get("/pies").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No one has shared a pie yet")));
    }

    private Pie alicesPie() {
        Charity oxfam = new Charity("auth0|oxfam", "Oxfam", 0);
        oxfam.setId(10L);
        Charity shelter = new Charity("auth0|shelter", "Shelter", 0);
        shelter.setId(20L);
        Pie pie = new Pie();
        pie.setId(5L);
        pie.setUser(alice);
        pie.setName("Monthly <giving>");
        pie.setVisibility(PieVisibility.PUBLIC);
        pie.getSlices().add(new PieSlice(pie, oxfam, 60));
        pie.getSlices().add(new PieSlice(pie, shelter, 40));
        return pie;
    }
}
