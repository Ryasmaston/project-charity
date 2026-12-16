package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PublicPieSort;
import com.example.project_charity.service.UserPreferences;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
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

    @MockitoBean
    private CategoryPreferenceService categoryPreferenceService;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
    private final User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 1000);

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(userRepository.findByAuth0Id("auth0|bob")).thenReturn(Optional.of(bob));
        when(pieService.copyCounts(any())).thenReturn(Map.of(5L, 2L));
        when(categoryPreferenceService.preferencesFor(anyLong())).thenReturn(new UserPreferences(Set.of(), Set.of(), Set.of()));
    }

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void piesPageListsPopularPiesWithACopyButton() throws Exception {
        when(pieService.publicPies(PublicPieSort.POPULAR, PiesPageController.PAGE_LIMIT)).thenReturn(List.of(alicesPie()));

        mvc.perform(get("/pies").param("view", "popular").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(view().name("pies/index"))
                .andExpect(model().attribute("view", "popular"))
                // users' pies have no cause chip or description
                .andExpect(content().string(not(containsString("Matches your causes"))))
                .andExpect(content().string(containsString("Monthly &lt;giving&gt;"))) // names are escaped
                .andExpect(content().string(containsString("by <span>alice</span>")))
                .andExpect(content().string(containsString("copied 2 times")))
                .andExpect(content().string(containsString("data-percentage=\"60\"")))
                .andExpect(content().string(containsString("href=\"/pies?draft=pie:5\"")))
                .andExpect(content().string(not(containsString("alice@example.com"))))
                // the shared header: Pies is current, and other pages than Home and Profile show the balance badge
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"font-medium text-stone-900\" aria-current=\"page\">Pies</a>")))
                .andExpect(content().string(containsString(">£10.00</span>")));
    }

    @Test
    void newTabAndUnknownTabs() throws Exception {
        mvc.perform(get("/pies").param("view", "new").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(model().attribute("view", "new"));
        verify(pieService).publicPies(PublicPieSort.NEW, PiesPageController.PAGE_LIMIT);

        mvc.perform(get("/pies").param("view", "bogus").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("view", "curated"));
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

        mvc.perform(get("/pies").param("view", "popular").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("canCopy", false))
                .andExpect(content().string(not(containsString("Copy to my pies"))))
                // charity accounts have no pies of their own
                .andExpect(content().string(not(containsString("id=\"pies-section\""))))
                .andExpect(content().string(not(containsString("src=\"/js/my-pies.js\""))))
                .andExpect(content().string(containsString("Other people&#39;s pies")));
    }

    // The home page's "Your pies" (pies/fragments :: myPies, filled in by /js/my-pies.js) comes first, then everyone else's
    @Test
    void usersSeeTheirOwnPiesAboveOtherPeoplesPies() throws Exception {
        when(pieService.publicPies(PublicPieSort.POPULAR, PiesPageController.PAGE_LIMIT)).thenReturn(List.of(alicesPie()));

        String html = mvc.perform(get("/pies").param("view", "popular").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).containsSubsequence(
                "<h1", "Pies</h1>", "See your pies, be inspired by what others have shared, or copy one to make it yours!",
                "id=\"pies-section\"", "Your pies</h2>", "Here are your current pies.", "id=\"new-pie\"",
                "id=\"pie-editor\"", "id=\"pie-list\"",
                "id=\"other-pies\"", "Other people&#39;s pies</h2>", "See what pies are popular and new with our users today.",
                "href=\"/pies?view=popular#other-pies\"", "Monthly &lt;giving&gt;",
                "src=\"/js/page-utils.js\"", "src=\"/js/my-pies.js\"");
        // the old link to the home page's section is gone; Copy opens the editor here
        assertThat(html).doesNotContain("Your pies →").contains("data-draft=\"pie:5\"");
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
        mvc.perform(get("/pies").param("view", "popular").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No one has shared a pie yet")));
        mvc.perform(get("/pies").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(containsString("No curated pies yet.")));
    }

    // ----- Curated pies -----

    // Curated is the default tab. Pies for the user's causes come first, each part in the list's order.
    @Test
    void curatedIsTheDefaultWithTheUsersCausesFirst() throws Exception {
        when(pieService.curatedPies()).thenReturn(List.of(
                curated(31L, "animals", "Furry Friends", CharityCategory.ANIMALS),
                curated(32L, "health", "Beating Disease", CharityCategory.HEALTH),
                curated(33L, "mental-health", "Mind Matters", CharityCategory.HEALTH)));
        when(categoryPreferenceService.preferencesFor(2L))
                .thenReturn(new UserPreferences(Set.of(CharityCategory.HEALTH), Set.of(), Set.of()));

        String html = mvc.perform(get("/pies").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("view", "curated"))
                .andExpect(content().string(containsString("font-medium bg-emerald-600 text-white\" aria-current=\"page\">Curated</a>")))
                .andExpect(content().string(containsString("Pies we&#39;ve put together for common causes.")))
                .andExpect(content().string(containsString("by <span>Project Charity</span>")))
                .andExpect(content().string(containsString("About Furry Friends.")))
                .andExpect(content().string(containsString(">Animals</span>")))
                .andExpect(content().string(containsString("href=\"/pies?draft=pie:31\"")))
                .andReturn().getResponse().getContentAsString();

        assertThat(html.indexOf("Beating Disease")).isLessThan(html.indexOf("Mind Matters"));
        assertThat(html.indexOf("Mind Matters")).isLessThan(html.indexOf("Furry Friends"));
        assertThat(html.split("Matches your causes", -1)).hasSize(3);   // on the two Health pies only
        verify(pieService, never()).publicPies(any(), anyInt());
    }

    // A pie for who the user wants to help (e.g. children) also counts as theirs, and its chip names them
    @Test
    void curatedPiesForWhoTheUserHelpsComeFirstToo() throws Exception {
        Pie children = curated(34L, "children", "Every Child Safe", null);
        children.setBeneficiary(CharityBeneficiary.CHILDREN);
        Pie later = curated(35L, "later-life", "Golden Years", null);
        later.setBeneficiary(CharityBeneficiary.ELDERLY);
        when(pieService.curatedPies()).thenReturn(List.of(
                curated(31L, "animals", "Furry Friends", CharityCategory.ANIMALS), children, later));
        when(categoryPreferenceService.preferencesFor(2L))
                .thenReturn(new UserPreferences(Set.of(), Set.of(CharityBeneficiary.ELDERLY), Set.of()));

        String html = mvc.perform(get("/pies").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Children</span>")))
                .andExpect(content().string(containsString(">Older people</span>")))
                .andReturn().getResponse().getContentAsString();

        assertThat(html.indexOf("Golden Years")).isLessThan(html.indexOf("Furry Friends"));
        assertThat(html.indexOf("Furry Friends")).isLessThan(html.indexOf("Every Child Safe"));
        assertThat(html.split("Matches your causes", -1)).hasSize(2);   // Golden Years only
    }

    // Charity accounts have no causes: the list's own order, no badges
    @Test
    void charityAccountsSeeCuratedPiesInTheListsOrder() throws Exception {
        when(pieService.curatedPies()).thenReturn(List.of(
                curated(31L, "animals", "Furry Friends", CharityCategory.ANIMALS),
                curated(32L, "health", "Beating Disease", CharityCategory.HEALTH)));

        String html = mvc.perform(get("/pies").with(as("auth0|charity", AccountRoleResolver.ROLE_CHARITY)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Matches your causes"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(html.indexOf("Furry Friends")).isLessThan(html.indexOf("Beating Disease"));
        verify(categoryPreferenceService, never()).preferencesFor(anyLong());
    }

    // A curated pie's own page (its share link) has its cause and description
    @Test
    void curatedPiePageShowsItsCauseAndDescription() throws Exception {
        when(pieService.getPublicPie(31L)).thenReturn(curated(31L, "animals", "Furry Friends", CharityCategory.ANIMALS));

        mvc.perform(get("/pies/31").with(as("auth0|bob", AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Animals</span>")))
                .andExpect(content().string(containsString("About Furry Friends.")))
                .andExpect(content().string(containsString("by <span>Project Charity</span>")))
                .andExpect(content().string(containsString("Copy to my pies")));
    }

    private static Pie curated(Long id, String key, String name, CharityCategory category) {
        Charity charity = new Charity("auth0|c" + id, "Charity " + id, 0);
        charity.setId(id * 10);
        Pie pie = new Pie();
        pie.setId(id);
        pie.setCuratedKey(key);
        pie.setName(name);
        pie.setCategory(category);
        pie.setDescription("About " + name + ".");
        pie.setVisibility(PieVisibility.PUBLIC);
        pie.getSlices().add(new PieSlice(pie, charity, 100));
        return pie;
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
