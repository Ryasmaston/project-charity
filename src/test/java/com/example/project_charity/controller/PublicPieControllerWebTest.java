package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityCategory;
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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicPieController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class PublicPieControllerWebTest {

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
        when(userRepository.findByAuth0Id("auth0|bob")).thenReturn(Optional.of(bob));
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void publicPiesShowTheOwnersUsernameButNoPrivateDetails() throws Exception {
        when(pieService.publicPies(PublicPieSort.POPULAR, 20)).thenReturn(List.of(alicesPie()));
        when(pieService.copyCounts(List.of(5L))).thenReturn(Map.of(5L, 4L));

        mvc.perform(get("/api/pies/public").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Monthly"))
                .andExpect(jsonPath("$[0].ownerName").value("alice"))
                .andExpect(jsonPath("$[0].mine").value(false))
                .andExpect(jsonPath("$[0].copyCount").value(4))
                .andExpect(jsonPath("$[0].slices[0].charityName").value("Oxfam"))
                // only curated pies have these
                .andExpect(jsonPath("$[0].description").doesNotExist())
                .andExpect(jsonPath("$[0].cause").doesNotExist())
                .andExpect(jsonPath("$[0].forYou").value(false))
                .andExpect(jsonPath("$..auth0Id").doesNotExist())
                .andExpect(jsonPath("$..email").doesNotExist())
                .andExpect(jsonPath("$..raisedPence").doesNotExist());
    }

    @Test
    void theOwnerSeesTheirPieMarkedAsTheirs() throws Exception {
        when(pieService.getPublicPie(5L)).thenReturn(alicesPie());

        mvc.perform(get("/api/pies/5").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.copyCount").value(0));
    }

    @Test
    void newSortAndLimitArePassedOn() throws Exception {
        mvc.perform(get("/api/pies/public").param("sort", "NEW").param("limit", "5")
                        .with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk());

        verify(pieService).publicPies(PublicPieSort.NEW, 5);
    }

    @Test
    void badSortOrLimitReturns400() throws Exception {
        for (String[] params : List.of(new String[]{"sort", "oldest"}, new String[]{"limit", "0"}, new String[]{"limit", "51"})) {
            mvc.perform(get("/api/pies/public").param(params[0], params[1])
                            .with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                    .andExpect(status().isBadRequest());
        }
        verify(pieService, never()).publicPies(any(), anyInt());
    }

    @Test
    void aPrivateOrMissingPieReturns404() throws Exception {
        when(pieService.getPublicPie(9L)).thenThrow(new PieNotFoundException("Pie not found: 9"));

        mvc.perform(get("/api/pies/9").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Pie not found"));
    }

    @Test
    void charityAccountsCanViewPublicPies() throws Exception {
        when(pieService.getPublicPie(5L)).thenReturn(alicesPie());

        mvc.perform(get("/api/pies/5").with(as("auth0|some-charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").value(false));
    }

    @Test
    void loggedOutVisitorsAreSentToLogIn() throws Exception {
        mvc.perform(get("/api/pies/public")).andExpect(status().is3xxRedirection());
    }

    // A curated pie: no owner, with its cause's short name and description. The home page's copy draft reads this.
    @Test
    void aCuratedPieHasNoOwnerAndCarriesItsCauseAndDescription() throws Exception {
        Pie curated = alicesPie();
        curated.setUser(null);
        curated.setCuratedKey("animals");
        curated.setCategory(CharityCategory.OVERSEAS_AID);
        curated.setDescription("Emergency aid worldwide.");
        when(pieService.getPublicPie(5L)).thenReturn(curated);

        mvc.perform(get("/api/pies/5").with(as("auth0|alice", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerName").doesNotExist())
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.cause").value("Overseas Aid"))
                .andExpect(jsonPath("$.description").value("Emergency aid worldwide."));
    }

    private Pie alicesPie() {
        Charity oxfam = new Charity("auth0|oxfam", "Oxfam", 0);
        oxfam.setId(10L);
        Pie pie = new Pie();
        pie.setId(5L);
        pie.setUser(alice);
        pie.setName("Monthly");
        pie.setVisibility(PieVisibility.PUBLIC);
        pie.setSharedAt(Instant.parse("2026-12-09T10:00:00Z"));
        pie.getSlices().add(new PieSlice(pie, oxfam, 100));
        return pie;
    }
}
