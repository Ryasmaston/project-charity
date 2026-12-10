package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.market.CharityMarketSummary;
import com.example.project_charity.market.IndexOverview;
import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketDataService;
import com.example.project_charity.market.MarketFilter;
import com.example.project_charity.market.MarketIndexCatalog;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.market.MarketMethodology;
import com.example.project_charity.market.MarketMethodology.IndexRules;
import com.example.project_charity.market.MarketMethodology.Methodology;
import com.example.project_charity.market.MarketMethodology.TrustCheckRule;
import com.example.project_charity.market.MarketSort;
import com.example.project_charity.market.TrustCheck;
import com.example.project_charity.market.TrustCheckResult;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.TrendingCharity;
import com.example.project_charity.service.UserPreferences;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static com.example.project_charity.security.AccountRoleResolver.ROLE_CHARITY;
import static com.example.project_charity.security.AccountRoleResolver.ROLE_USER;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MarketsPageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class, MarketIndexCatalog.class,
        OperatingAreaCatalog.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
public class MarketsPageControllerTest {

    private static final String ATTRIBUTION =
            "Data from the Charity Commission Register of Charities, under the Open Government Licence v3.0.";
    private static final String SET_PREFERENCES = "Set your causes and areas to see this";
    private static final String ROTATION_NOTE = "This list is shuffled daily so different charities get noticed.";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketService marketService;

    @MockitoBean
    private MarketIndexService marketIndexService;

    @MockitoBean
    private MarketDataService marketDataService;

    // Needed by NavModelAdvice (the shared header's points badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CategoryPreferenceService categoryPreferenceService;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private MarketMethodology marketMethodology;

    private static final OperatingArea BRISTOL =
            new OperatingArea("Bristol City", OperatingArea.Kind.LOCAL_AUTHORITY, "England");

    private static final TrendingCharity BEES = new TrendingCharity(1, 7L, "Save the Bees", 120, 80, 4, 42.0);
    private static final TrendingCharity OCEAN = new TrendingCharity(2, 9L, "Ocean Cleanup", 60, 0, 2, null);
    private static final TrendingCharity SHELTER = new TrendingCharity(3, 4L, "Shelter", 30, 40, 2, -25.0);

    @BeforeEach
    void setUp() {
        // alice is a user account; auth0|charity is a charity account, so has no users row
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        when(categoryPreferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(marketDataService.area("Bristol City")).thenReturn(Optional.of(BRISTOL));
    }

    private static OidcLoginRequestPostProcessor as(String subject, String role) {
        return oidcLogin().idToken(t -> t.subject(subject)).authorities(new SimpleGrantedAuthority(role));
    }

    private static OidcLoginRequestPostProcessor alice() {
        return as("auth0|alice", ROLE_USER);
    }

    private static OidcLoginRequestPostProcessor charityAccount() {
        return as("auth0|charity", ROLE_CHARITY);
    }

    // --- Markets home ---

    @Test
    public void homeShowsEveryPublicIndexWithCountAndCommunityLink() throws Exception {
        when(marketIndexService.listIndices()).thenReturn(List.of(
                new IndexOverview("hidden-gems", "Hidden Gems", "Small, focused, active charities.", 43_551),
                new IndexOverview("cause-animals", "Animals", "Focused charities working on animals.", 1_200),
                new IndexOverview("well-run", "Well-Run", "Charities that pass our trust checks.", 1)));

        mockMvc.perform(get("/markets").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/index"))
                .andExpect(content().string(containsString(
                        "Real data on every registered charity in England and Wales, updated daily.")))
                .andExpect(content().string(stringContainsInOrder(
                        "Hidden Gems", "Small, focused, active charities.", "43,551 charities",
                        "Well-Run", "1 charity", "Causes", "Animals", "1,200 charities")))
                .andExpect(content().string(containsString("href=\"/markets/indices/hidden-gems\"")))
                .andExpect(content().string(containsString("href=\"/markets/indices/cause-animals\"")))
                .andExpect(content().string(containsString("href=\"/markets/indices/well-run\"")))
                .andExpect(content().string(containsString("href=\"/markets/community\"")))
                .andExpect(content().string(containsString("Community activity")))
                .andExpect(content().string(containsString("href=\"/markets/explore\"")))
                .andExpect(content().string(containsString("Explore all charities")));
    }

    static Stream<Arguments> personalCards() {
        UserPreferences both = new UserPreferences(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Bristol"));
        UserPreferences causesOnly = new UserPreferences(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of());
        return Stream.of(
                arguments("user with causes and areas", alice(), both, allOf(
                        containsString("href=\"/markets/indices/for-you\""),
                        containsString("href=\"/markets/indices/local-heroes\""),
                        containsString(">Personal</h2>"),
                        not(containsString(">For you</h2>")),
                        not(containsString(SET_PREFERENCES)))),
                arguments("user with causes only", alice(), causesOnly, allOf(
                        containsString("href=\"/markets/indices/for-you\""),
                        not(containsString("href=\"/markets/indices/local-heroes\"")),
                        containsString(SET_PREFERENCES))),
                arguments("user with no preferences", alice(), UserPreferences.none(), allOf(
                        stringContainsInOrder("For You", SET_PREFERENCES, "Local Heroes", SET_PREFERENCES),
                        not(containsString("href=\"/markets/indices/for-you\"")),
                        containsString("<a href=\"/profile\" class=\"block rounded-xl"))),
                arguments("charity account", charityAccount(), UserPreferences.none(), allOf(
                        not(containsString("For You")),
                        not(containsString("Local Heroes")),
                        not(containsString(SET_PREFERENCES)))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    public void personalCards(String description, OidcLoginRequestPostProcessor login, UserPreferences prefs,
                              Matcher<String> page) throws Exception {
        when(categoryPreferenceService.preferencesFor(1L)).thenReturn(prefs);

        mockMvc.perform(get("/markets").with(login))
                .andExpect(status().isOk())
                .andExpect(content().string(page));
    }

    // --- Index page ---

    private static CharityMarketSummary bristolBees() {
        List<TrustCheckResult> checks = Arrays.stream(TrustCheck.values())
                .map(check -> new TrustCheckResult(check, check != TrustCheck.KEY_POLICIES))
                .toList();
        return new CharityMarketSummary(123L, "Bristol Bees", "10k-25k", 44_980L, 40_000L, new BigDecimal("17.9"),
                List.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT, CharityCategory.EDUCATION,
                        CharityCategory.HEALTH),
                List.of(),
                List.of(new OperatingArea("Bristol", OperatingArea.Kind.LOCAL_AUTHORITY, "England"),
                        new OperatingArea("Somerset", OperatingArea.Kind.LOCAL_AUTHORITY, "England"),
                        new OperatingArea("Devon", OperatingArea.Kind.LOCAL_AUTHORITY, "England")),
                true, true, true, Instant.parse("2026-12-10T03:00:00Z"), checks);
    }

    private void givenIndex(String id, String name, boolean personal, boolean needsPreferences,
                            List<CharityMarketSummary> charities) {
        when(marketIndexService.getIndex(eq(id), eq(MarketsPageController.INDEX_LIMIT), any()))
                .thenReturn(Optional.of(new IndexResult(id, name, name + " description.", personal,
                        needsPreferences, charities)));
    }

    @Test
    public void indexPageShowsFormattedCharityRow() throws Exception {
        givenIndex("hidden-gems", "Hidden Gems", false, false, List.of(bristolBees()));

        mockMvc.perform(get("/markets/indices/hidden-gems").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/index-page"))
                .andExpect(content().string(stringContainsInOrder("Hidden Gems", "Hidden Gems description.")))
                .andExpect(content().string(containsString(
                        "<a href=\"/charities/123\" class=\"font-medium text-emerald-700 hover:underline\">Bristol Bees</a>")))
                .andExpect(content().string(containsString("£10k–£25k")))
                .andExpect(content().string(containsString("£44,980")))
                .andExpect(content().string(containsString("+17.9%")))
                .andExpect(content().string(stringContainsInOrder(
                        "Animals", "Environment / conservation / heritage", "Education / training", "+1 more")))
                .andExpect(content().string(not(containsString("The advancement of health"))))
                .andExpect(content().string(stringContainsInOrder("Bristol", "Somerset", "+1 more")))
                .andExpect(content().string(not(containsString("Devon"))))
                .andExpect(content().string(containsString("5 of 6 trust checks")))
                .andExpect(content().string(stringContainsInOrder(
                        "✓", "Files on time", "✗", "Key policies", "✓", "Established", "✓", "Gift Aid",
                        "✓", "Stable income", "✓", "In good standing")))
                .andExpect(content().string(containsString("On our app")));
    }

    static Stream<Arguments> indexPageMessages() {
        return Stream.of(
                arguments("hidden-gems", "Hidden Gems", alice(), false, containsString(ROTATION_NOTE)),
                arguments("well-run", "Well-Run", alice(), false, containsString(ROTATION_NOTE)),
                arguments("small-and-growing", "Small & Growing", alice(), false,
                        not(containsString(ROTATION_NOTE))),
                arguments("for-you", "For You", alice(), true, allOf(
                        containsString(SET_PREFERENCES),
                        containsString("<a href=\"/profile\" class=\"font-medium text-emerald-700"),
                        not(containsString(ROTATION_NOTE)))),
                arguments("local-heroes", "Local Heroes", alice(), true, allOf(
                        containsString(SET_PREFERENCES), containsString(ROTATION_NOTE))),
                arguments("for-you", "For You", charityAccount(), true, allOf(
                        containsString("Personal lists are for donor accounts"),
                        containsString("<a href=\"/markets\" class=\"font-medium text-emerald-700"),
                        not(containsString(SET_PREFERENCES)))));
    }

    @ParameterizedTest(name = "{0} as {2}")
    @MethodSource
    public void indexPageMessages(String id, String name, OidcLoginRequestPostProcessor login,
                                  boolean needsPreferences, Matcher<String> page) throws Exception {
        boolean personal = id.equals("for-you") || id.equals("local-heroes");
        givenIndex(id, name, personal, needsPreferences, needsPreferences ? List.of() : List.of(bristolBees()));

        mockMvc.perform(get("/markets/indices/" + id).with(login))
                .andExpect(status().isOk())
                .andExpect(content().string(page));
    }

    @Test
    public void unknownIndexShowsFriendlyNotFound() throws Exception {
        mockMvc.perform(get("/markets/indices/no-such-index").with(alice()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("markets/not-found"))
                .andExpect(content().string(containsString("href=\"/markets\"")));
    }

    // --- Explore ---

    private static final String NO_MATCHES = "No charities match these filters.";

    private static MarketFilter.MarketFilterBuilder defaults() {
        return MarketFilter.builder().limit(MarketsPageController.INDEX_LIMIT);
    }

    static Stream<Arguments> exploreFieldsReachFilter() {
        return Stream.of(
                arguments("", defaults()),
                arguments("category=ANIMALS", defaults().categories(Set.of(CharityCategory.ANIMALS))),
                arguments("beneficiary=CHILDREN", defaults().beneficiaries(Set.of(CharityBeneficiary.CHILDREN))),
                arguments("area=Bristol City", defaults().areas(Set.of(BRISTOL))),
                arguments("minIncome=1000&maxIncome=5000", defaults().minIncome(1000L).maxIncome(5000L)),
                arguments("sort=INCOME_CHANGE", defaults().sort(MarketSort.INCOME_CHANGE)),
                arguments("includeNotInGoodStanding=true", defaults().inGoodStandingOnly(false)),
                arguments("includeNonClassic=true", defaults().classicOnly(false)),
                // the form sends every field, blank when not chosen
                arguments("category=&beneficiary=&area=&minIncome=&maxIncome=&sort=", defaults()));
    }

    @ParameterizedTest(name = "?{0}")
    @MethodSource
    public void exploreFieldsReachFilter(String query, MarketFilter.MarketFilterBuilder expected) throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of());

        mockMvc.perform(get("/markets/explore?" + query).with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/explore"));

        verify(marketDataService).search(expected.build());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "minIncome=500&maxIncome=100|Min income can't be more than max income.",
            "minIncome=abc|Income must be a whole number of pounds, 0 or more.",
            "maxIncome=-5|Income must be a whole number of pounds, 0 or more.",
            "area=Atlantis|Some filters weren't recognised. Please choose from the lists."})
    public void exploreInvalidInputShowsMessage(String queryAndMessage) throws Exception {
        String[] parts = queryAndMessage.split("\\|");

        mockMvc.perform(get("/markets/explore?" + parts[0]).with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/explore"))
                .andExpect(content().string(containsString(parts[1].replace("'", "&#39;"))))
                .andExpect(content().string(not(containsString(NO_MATCHES))));

        verify(marketDataService, never()).search(any());
    }

    @Test
    public void exploreKeepsSubmittedValues() throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of(bristolBees()));
        MockHttpServletRequestBuilder request = get("/markets/explore")
                .param("category", "ANIMALS").param("beneficiary", "CHILDREN").param("area", "Bristol City")
                .param("minIncome", "1000").param("maxIncome", "50000").param("sort", "INCOME")
                .param("includeNotInGoodStanding", "true").param("includeNonClassic", "true");

        mockMvc.perform(request.with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<option value=\"ANIMALS\" selected=\"selected\">")))
                .andExpect(content().string(containsString("<option value=\"CHILDREN\" selected=\"selected\">")))
                .andExpect(content().string(containsString("<option value=\"Bristol City\" selected=\"selected\">")))
                .andExpect(content().string(containsString("<option value=\"INCOME\" selected=\"selected\">")))
                .andExpect(content().string(containsString("name=\"minIncome\" value=\"1000\"")))
                .andExpect(content().string(containsString("name=\"maxIncome\" value=\"50000\"")))
                .andExpect(content().string(containsString(
                        "name=\"includeNotInGoodStanding\" value=\"true\" checked=\"checked\"")))
                .andExpect(content().string(containsString(
                        "name=\"includeNonClassic\" value=\"true\" checked=\"checked\"")))
                // results use the shared 05a charity row
                .andExpect(content().string(containsString(
                        "<a href=\"/charities/123\" class=\"font-medium text-emerald-700 hover:underline\">Bristol Bees</a>")));
    }

    @Test
    public void exploreShowsMessageWhenNoResults() throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of());

        mockMvc.perform(get("/markets/explore").with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(NO_MATCHES)));
    }

    // --- How we measure this ---

    private static Methodology methodology(String hiddenGemsIncome) {
        return new Methodology("The Register", Instant.parse("2026-12-10T04:30:00Z"),
                List.of("At most 50 charities per index."),
                List.of(new IndexRules("hidden-gems", "Hidden Gems", "Small, focused, active charities.",
                        List.of("Income from " + hiddenGemsIncome + "."))),
                List.of(TrustCheck.ESTABLISHED),
                List.of(new TrustCheckRule(TrustCheck.ESTABLISHED, "Established", "Registered at least 5 years ago.")),
                List.of("Impact: what difference a charity makes."),
                List.of("We never rank charities by running costs."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"£1,000 to £100,000", "£2,000 to £250,000"})
    public void methodologyPageShowsTheRulesFromMarketMethodology(String income) throws Exception {
        when(marketMethodology.methodology()).thenReturn(methodology(income));

        mockMvc.perform(get("/markets/methodology").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/methodology"))
                .andExpect(content().string(stringContainsInOrder(
                        "The Register", "10 December 2026, 04:30",
                        "At most 50 charities per index.",
                        "Hidden Gems", "Small, focused, active charities.", "Income from " + income + ".",
                        "Established", "Registered at least 5 years ago.")))
                .andExpect(content().string(not(containsString(
                        income.startsWith("£1,") ? "£250,000" : "£100,000"))));
    }

    @Test
    public void methodologyPageShowsWhatWeCantMeasureAndThingsToKnow() throws Exception {
        when(marketMethodology.methodology()).thenReturn(methodology("£1,000 to £100,000"));

        mockMvc.perform(get("/markets/methodology").with(alice()))
                .andExpect(content().string(stringContainsInOrder(
                        "What we can", "Impact: what difference a charity makes.",
                        "Things to know", "We never rank charities by running costs.")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/markets|How do we measure this? →", "/markets/indices/hidden-gems|How this list is chosen"})
    public void methodologyLinks(String pathAndLink) throws Exception {
        String[] parts = pathAndLink.split("\\|");
        givenIndex("hidden-gems", "Hidden Gems", false, false, List.of(bristolBees()));

        mockMvc.perform(get(parts[0]).with(alice()))
                .andExpect(content().string(containsString(
                        "<a href=\"/markets/methodology\" class=\"font-medium text-emerald-700 hover:underline\">"
                                + parts[1] + "</a>")));
    }

    // --- On every market page ---

    @ParameterizedTest
    @ValueSource(strings = {"/markets", "/markets/community", "/markets/indices/hidden-gems",
            "/markets/indices/no-such-index", "/markets/explore", "/markets/methodology"})
    public void attributionOnEveryMarketPage(String path) throws Exception {
        givenIndex("hidden-gems", "Hidden Gems", false, false, List.of(bristolBees()));
        when(marketMethodology.methodology()).thenReturn(methodology("£1,000 to £100,000"));

        mockMvc.perform(get(path).with(alice()))
                .andExpect(content().string(containsString(ATTRIBUTION)))
                .andExpect(content().string(not(containsString("endorse"))))
                .andExpect(content().string(not(containsString("partner"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/markets", "/markets/community", "/markets/indices/hidden-gems", "/markets/explore",
            "/markets/methodology"})
    public void loggedOutUsersAreRedirectedToLogin(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/okta"));
    }

    // --- Community activity (the Popular/Rising view that used to be /markets) ---

    @Test
    public void testMarketsPageRendersPopularList() throws Exception {
        List<TrendingCharity> popular = List.of(BEES, OCEAN, SHELTER);
        when(marketService.getPopular(10)).thenReturn(popular);

        mockMvc.perform(get("/markets/community").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/community"))
                .andExpect(model().attribute("charities", popular))
                .andExpect(model().attribute("view", "popular"))
                .andExpect(content().string(containsString("Save the Bees")))
                .andExpect(content().string(containsString("Ocean Cleanup")))
                .andExpect(content().string(containsString("+42.0%")))
                .andExpect(content().string(containsString("-25.0%")))
                .andExpect(content().string(containsString("donations made in this app")));
    }

    @Test
    public void testMarketsPageRisingTab() throws Exception {
        List<TrendingCharity> rising = List.of(BEES);
        when(marketService.getRising(10)).thenReturn(rising);

        mockMvc.perform(get("/markets/community").param("view", "rising").with(alice()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("charities", rising))
                .andExpect(model().attribute("view", "rising"));

        verify(marketService, never()).getPopular(anyInt());
    }

    @Test
    public void testMarketsPageUnknownViewFallsBackToPopular() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES));

        mockMvc.perform(get("/markets/community").param("view", "bogus").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/community"))
                .andExpect(model().attribute("view", "popular"));

        verify(marketService).getPopular(10);
    }

    @Test
    public void testMarketsPageFormatsLargePercentagesWithThousandsSeparator() throws Exception {
        TrendingCharity rocket = new TrendingCharity(1, 5L, "Rocket Fund", 2469, 200, 12, 1234.5);
        when(marketService.getRising(10)).thenReturn(List.of(rocket));

        mockMvc.perform(get("/markets/community").param("view", "rising").with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("+1,234.5%")));
    }

    @Test
    public void testMarketsPageShowsMessageWhenEmpty() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of());

        mockMvc.perform(get("/markets/community").with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No donations to show here yet")));
    }

    @Test
    public void testMarketsPageHasTabsAndActiveMarketsLink() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES));

        mockMvc.perform(get("/markets/community").with(alice()))
                .andExpect(content().string(containsString("href=\"/markets/community?view=popular\"")))
                .andExpect(content().string(containsString("href=\"/markets/community?view=rising\"")))
                .andExpect(content().string(containsString("aria-current=\"page\"")))
                .andExpect(content().string(not(containsString("profit"))))
                .andExpect(content().string(not(containsString("returns"))));
    }
}
