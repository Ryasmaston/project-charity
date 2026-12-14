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
import com.example.project_charity.market.TrustCheck;
import com.example.project_charity.market.TrustCheckResult;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.UserPreferences;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.example.project_charity.security.AccountRoleResolver.ROLE_CHARITY;
import static com.example.project_charity.security.AccountRoleResolver.ROLE_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesRegex;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    @Autowired
    private OperatingAreaCatalog areaCatalog;

    @MockitoBean
    private MarketIndexService marketIndexService;

    @MockitoBean
    private MarketDataService marketDataService;

    // Needed by NavModelAdvice (the shared header's balance badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CategoryPreferenceService categoryPreferenceService;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private MarketMethodology marketMethodology;

    @MockitoBean
    private SavedCharityService savedCharityService;

    private static final OperatingArea BRISTOL =
            new OperatingArea("Bristol City", OperatingArea.Kind.LOCAL_AUTHORITY, "England");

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

    /** A link to href whose text is exactly text. */
    private static Matcher<String> link(String href, String text) {
        return matchesRegex("(?s).*<a href=\"" + Pattern.quote(href) + "\"[^>]*>\\s*" + Pattern.quote(text)
                + "\\s*</a>.*");
    }

    /** 4 causes and 3 areas, so rows show "+1 more" causes and "+2 more" areas; 5 of 6 trust checks passed. */
    private static CharityMarketSummary charity(long number, String name) {
        return charity(number, name, null);
    }

    private static CharityMarketSummary charity(long number, String name, Long charityId) {
        List<TrustCheckResult> checks = Arrays.stream(TrustCheck.values())
                .map(check -> new TrustCheckResult(check, check != TrustCheck.KEY_POLICIES))
                .toList();
        return new CharityMarketSummary(number, name, "10k-25k", 44_980L, 40_000L, new BigDecimal("17.9"),
                List.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT, CharityCategory.EDUCATION,
                        CharityCategory.GENERAL),
                List.of(),
                List.of(new OperatingArea("Bristol", OperatingArea.Kind.LOCAL_AUTHORITY, "England"),
                        new OperatingArea("Somerset", OperatingArea.Kind.LOCAL_AUTHORITY, "England"),
                        new OperatingArea("Devon", OperatingArea.Kind.LOCAL_AUTHORITY, "England")),
                true, true, charityId, Instant.parse("2026-12-10T03:00:00Z"), checks);
    }

    private static CharityMarketSummary bristolBees() {
        return charity(123L, "Bristol Bees");
    }

    private void givenList(String id, String name, boolean personal, boolean needsPreferences,
                           List<CharityMarketSummary> charities) {
        when(marketIndexService.getIndex(eq(id), anyInt(), any()))
                .thenReturn(Optional.of(new IndexResult(id, name, name + " description.", personal,
                        needsPreferences, charities)));
    }

    // --- Discover home ---

    @Test
    public void homeShowsFourBoxesForUserWithPreferences() throws Exception {
        when(categoryPreferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Bristol")));
        List<String> ids = List.of("for-you", "local-heroes", "hidden-gems", "small-and-growing");
        for (int i = 0; i < ids.size(); i++) {
            long first = (i + 1) * 100L;
            givenList(ids.get(i), "List " + i, ids.get(i).equals("for-you") || ids.get(i).equals("local-heroes"),
                    false, IntStream.range(0, 5).mapToObj(n -> charity(first + n, "Charity " + (first + n))).toList());
        }

        mockMvc.perform(get("/discover").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("discover/home"))
                .andExpect(content().string(stringContainsInOrder("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>")))
                .andExpect(content().string(stringContainsInOrder(
                        // More comes after each box's charities
                        "List 0", "List 0 description.", "Charity 100", "Charity 104", "/discover/for-you",
                        "List 1", "Charity 200", "Charity 204", "/discover/local-heroes",
                        "List 2", "Charity 300", "Charity 304", "/discover/hidden-gems",
                        "List 3", "Charity 400", "Charity 404", "/discover/small-and-growing",
                        "Causes")))
                .andExpect(content().string(allOf(
                        link("/discover/hidden-gems", "More"),
                        link("/charities/300", "Charity 300"),
                        not(containsString(SET_PREFERENCES)),
                        not(containsString("trust checks")))))
                // the compact row: up to 3 causes, the first area
                .andExpect(content().string(stringContainsInOrder(
                        "Charity 300", ">Animals</li>", ">Environment</li>", ">Education</li>", "+1 more", "Bristol", "+2 more")))
                .andExpect(content().string(not(containsString(">General<"))))
                .andExpect(content().string(not(containsString("Somerset"))));

        for (String id : ids) {
            verify(marketIndexService).getIndex(eq(id), eq(MarketsPageController.BOX_LIMIT), any());
        }
        assertThat(MarketsPageController.BOX_LIMIT).isEqualTo(5);
    }

    static Stream<Arguments> homePersonalBoxes() {
        return Stream.of(
                arguments("user with no preferences", alice(), allOf(
                        stringContainsInOrder("For You", SET_PREFERENCES, "Local Heroes", SET_PREFERENCES,
                                "Hidden Gems", "Small and Growing"),
                        link("/profile", SET_PREFERENCES),
                        not(containsString("/discover/for-you")),
                        not(containsString("/discover/local-heroes")))),
                arguments("charity account", charityAccount(), allOf(
                        stringContainsInOrder("Hidden Gems", "/discover/hidden-gems",
                                "Small and Growing", "/discover/small-and-growing"),
                        not(containsString("For You")),
                        not(containsString("Local Heroes")),
                        not(containsString(SET_PREFERENCES)))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    public void homePersonalBoxes(String description, OidcLoginRequestPostProcessor login, Matcher<String> page)
            throws Exception {
        givenList("for-you", "For You", true, true, List.of());
        givenList("local-heroes", "Local Heroes", true, true, List.of());
        givenList("hidden-gems", "Hidden Gems", false, false, List.of());
        givenList("small-and-growing", "Small and Growing", false, false, List.of());

        mockMvc.perform(get("/discover").with(login))
                .andExpect(status().isOk())
                .andExpect(content().string(page));
    }

    @Test
    public void homeCauseBubblesShowShortNamesAndLinkToCausePages() throws Exception {
        String page = mockMvc.perform(get("/discover").with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        link("/discover/causes/faith", "Faith"),
                        link("/discover/causes/arts-and-culture", "Arts &amp; Culture"),
                        link("/discover/causes/forces-and-veterans", "Forces &amp; Veterans"),
                        link("/discover/causes/overseas-aid", "Overseas Aid"),
                        not(containsString("/discover/causes/general")),
                        not(containsString("/discover/causes/other")))))
                .andReturn().getResponse().getContentAsString();

        assertThat(count(page, "href=\"/discover/causes/")).isEqualTo(15);

        verify(marketIndexService, never()).listIndices();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/discover|/discover/search|Advanced search",
            "/discover|/discover/methodology|How do we measure this?",
            "/discover/hidden-gems|/discover/methodology|How this list is chosen"})
    public void discoverLinks(String pageHrefAndText) throws Exception {
        String[] parts = pageHrefAndText.split("\\|");
        givenList("hidden-gems", "Hidden Gems", false, false, List.of(bristolBees()));

        mockMvc.perform(get(parts[0]).with(alice()))
                .andExpect(content().string(link(parts[1], parts[2])));
    }

    // --- Full list page ---

    @Test
    public void listPageShowsFullRowWithTrustChecks() throws Exception {
        givenList("hidden-gems", "Hidden Gems", false, false, List.of(bristolBees()));

        mockMvc.perform(get("/discover/hidden-gems").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("discover/list"))
                .andExpect(content().string(stringContainsInOrder("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>")))
                .andExpect(content().string(stringContainsInOrder("Hidden Gems", "Hidden Gems description.")))
                .andExpect(content().string(link("/charities/123", "Bristol Bees")))
                .andExpect(content().string(stringContainsInOrder("aria-hidden=\"true\"><span>BB</span>", "Bristol Bees</a>")))
                // The 32px avatar gets a smaller corner than the bigger ones, so square logos aren't clipped to a circle
                .andExpect(content().string(stringContainsInOrder("h-8 w-8 rounded-lg text-xs\"", "aria-hidden=\"true\"><span>BB</span>")))
                .andExpect(content().string(stringContainsInOrder(
                        ">Animals</li>", ">Environment</li>", ">Education</li>", "+1 more",
                        "Bristol", "+2 more", "5 of 6 trust checks",
                        "✓", "Files on time", "✗", "Key policies", "✓", "Established", "✓", "Gift Aid",
                        "✓", "Stable income", "✓", "In good standing")))
                .andExpect(content().string(not(containsString("Somerset"))));

        verify(marketIndexService).getIndex(eq("hidden-gems"), eq(MarketsPageController.INDEX_LIMIT), any());
    }

    static Stream<Arguments> listPageMessages() {
        return Stream.of(
                arguments("hidden-gems", "Hidden Gems", alice(), false, containsString(ROTATION_NOTE)),
                arguments("small-and-growing", "Small & Growing", alice(), false,
                        not(containsString(ROTATION_NOTE))),
                arguments("for-you", "For You", alice(), true, allOf(
                        containsString(SET_PREFERENCES),
                        link("/profile", "Go to your profile"),
                        not(containsString(ROTATION_NOTE)))),
                arguments("local-heroes", "Local Heroes", alice(), true, allOf(
                        containsString(SET_PREFERENCES), containsString(ROTATION_NOTE))),
                arguments("for-you", "For You", charityAccount(), true, allOf(
                        containsString("Personal lists are for donor accounts"),
                        link("/discover", "Back to Discover"),
                        not(containsString(SET_PREFERENCES)))));
    }

    @ParameterizedTest(name = "{0} as {2}")
    @MethodSource
    public void listPageMessages(String id, String name, OidcLoginRequestPostProcessor login,
                                 boolean needsPreferences, Matcher<String> page) throws Exception {
        boolean personal = id.equals("for-you") || id.equals("local-heroes");
        givenList(id, name, personal, needsPreferences, needsPreferences ? List.of() : List.of(bristolBees()));

        mockMvc.perform(get("/discover/" + id).with(login))
                .andExpect(status().isOk())
                .andExpect(content().string(page));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/discover/no-such-list", "/discover/cause-animals", "/discover/causes/no-such-cause",
            "/discover/well-run", "/discover/causes/religion", "/discover/causes/armed-forces"})
    public void unknownListOrCauseShowsFriendlyNotFound(String path) throws Exception {
        mockMvc.perform(get(path).with(alice()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("discover/not-found"))
                .andExpect(content().string(link("/discover", "Back to Discover")));
    }

    // --- Cause page ---

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            faith            | cause-religion | Faith              | Faith-based charities whose work also reaches
            arts-and-culture | cause-arts     | Arts &amp; Culture | Theatres, museums, music, galleries
            animals          | cause-animals  | Animals            | Rescue centres, sanctuaries and welfare charities
            """)
    public void causePageShowsShortNameDescriptionCountAndList(String slug, String id, String name,
                                                               String description) throws Exception {
        when(marketIndexService.listIndices()).thenReturn(List.of(
                new IndexOverview(id, "Old name", "Old description.", 1_879)));
        givenList(id, "Old name", false, false, List.of(bristolBees()));

        mockMvc.perform(get("/discover/causes/" + slug).with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("discover/cause"))
                .andExpect(content().string(stringContainsInOrder("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>")))
                .andExpect(content().string(stringContainsInOrder(
                        "<title>" + name + " · Project Charity</title>",
                        "<h1", name + "</h1>", description,
                        "1,879 charities",
                        "Bristol Bees", "5 of 6 trust checks")));

        verify(marketIndexService).getIndex(id, MarketsPageController.INDEX_LIMIT, Optional.empty());
    }

    // --- Advanced search ---

    private static final String NO_MATCHES = "No charities match these filters.";

    private static MarketFilter.MarketFilterBuilder defaults() {
        return MarketFilter.builder().limit(MarketsPageController.INDEX_LIMIT);
    }

    static Stream<Arguments> searchFieldsReachFilter() {
        return Stream.of(
                arguments("", defaults()),
                arguments("category=ANIMALS", defaults().categories(Set.of(CharityCategory.ANIMALS))),
                arguments("beneficiary=CHILDREN", defaults().beneficiaries(Set.of(CharityBeneficiary.CHILDREN))),
                arguments("area=Bristol City", defaults().areas(Set.of(BRISTOL))),
                // the form sends every field, blank when not chosen
                arguments("category=&beneficiary=&area=", defaults()),
                // the removed filters are ignored
                arguments("minIncome=1000&sort=INCOME&includeNonClassic=true", defaults()));
    }

    @ParameterizedTest(name = "?{0}")
    @MethodSource
    public void searchFieldsReachFilter(String query, MarketFilter.MarketFilterBuilder expected) throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of());

        mockMvc.perform(get("/discover/search?" + query).with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("discover/search"))
                .andExpect(content().string(stringContainsInOrder("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>")));

        verify(marketDataService).search(expected.build());
    }

    @ParameterizedTest
    // GENERAL and OTHER are categories but not causes, so the dropdown doesn't offer them
    @ValueSource(strings = {"category=NOPE", "category=GENERAL", "category=OTHER", "beneficiary=NOPE",
            "area=Atlantis"})
    public void searchInvalidInputShowsMessage(String query) throws Exception {
        mockMvc.perform(get("/discover/search?" + query).with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "Some filters weren&#39;t recognised. Please choose from the lists.")))
                .andExpect(content().string(not(containsString(NO_MATCHES))));

        verify(marketDataService, never()).search(any());
    }

    @Test
    public void searchKeepsSubmittedValues() throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of(bristolBees()));
        MockHttpServletRequestBuilder request = get("/discover/search")
                .param("category", "ANIMALS").param("beneficiary", "CHILDREN").param("area", "Bristol City");

        mockMvc.perform(request.with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<option value=\"ANIMALS\" selected=\"selected\">")))
                // the 15 causes by short name, in the grid's order
                .andExpect(content().string(stringContainsInOrder(
                        "<option value=\"EDUCATION\">Education</option>", "<option value=\"RELIGION\">Faith</option>",
                        "<option value=\"ARMED_FORCES\">Forces &amp; Veterans</option>",
                        "<option value=\"RECREATION\">Leisure</option>")))
                .andExpect(content().string(allOf(
                        not(containsString("value=\"GENERAL\"")), not(containsString("value=\"OTHER\"")))))
                .andExpect(content().string(containsString("<option value=\"CHILDREN\" selected=\"selected\">")))
                .andExpect(content().string(containsString("<option value=\"Bristol City\" selected=\"selected\">")))
                // results use the full row
                .andExpect(content().string(stringContainsInOrder("Bristol Bees", "5 of 6 trust checks")));
    }

    @Test
    public void searchHasLocationFilterAndEveryArea() throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of());

        String page = mockMvc.perform(get("/discover/search").with(alice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("src=\"/js/area-filter.js\"")))
                .andReturn().getResponse().getContentAsString();

        // the filter only helps pick, so it has no name and isn't submitted
        java.util.regex.Matcher filter = Pattern.compile("<input[^>]*id=\"area-filter\"[^>]*>").matcher(page);
        assertThat(filter.find()).isTrue();
        assertThat(filter.group()).contains("placeholder=\"Filter, e.g. Leeds\"", "role=\"combobox\"")
                .doesNotContain("name=");

        java.util.regex.Matcher select = Pattern.compile("(?s)<select[^>]*name=\"area\".*?</select>").matcher(page);
        assertThat(select.find()).isTrue();
        int areas = areaCatalog.regions().size() + areaCatalog.localAuthorities().size()
                + areaCatalog.countries().size();
        assertThat(select.group().split("<option", -1).length - 1).isEqualTo(areas + 1);

        // the suggestion list starts hidden; area-filter.js fills it as you type
        assertThat(page).containsPattern("<ul id=\"area-suggestions\" role=\"listbox\"[^>]*class=\"[^\"]*\\bhidden\\b");
    }

    @Test
    public void searchShowsMessageWhenNoResults() throws Exception {
        when(marketDataService.search(any())).thenReturn(List.of());

        mockMvc.perform(get("/discover/search").with(alice()))
                .andExpect(content().string(containsString(NO_MATCHES)));
    }

    // --- How we measure this ---

    private static Methodology methodology(String hiddenGemsIncome) {
        return new Methodology("The Register", Instant.parse("2026-12-10T04:30:00Z"),
                List.of("At most 50 charities per list."),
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

        mockMvc.perform(get("/discover/methodology").with(alice()))
                .andExpect(status().isOk())
                .andExpect(view().name("discover/methodology"))
                .andExpect(content().string(stringContainsInOrder(
                        "The Register", "10 December 2026, 04:30",
                        "At most 50 charities per list.",
                        "Hidden Gems", "Small, focused, active charities.", "Income from " + income + ".",
                        "Established", "Registered at least 5 years ago.")))
                .andExpect(content().string(not(containsString(
                        income.startsWith("£1,") ? "£250,000" : "£100,000"))));
    }

    @Test
    public void methodologyPageShowsWhatWeCantMeasureAndThingsToKnow() throws Exception {
        when(marketMethodology.methodology()).thenReturn(methodology("£1,000 to £100,000"));

        mockMvc.perform(get("/discover/methodology").with(alice()))
                .andExpect(content().string(stringContainsInOrder(
                        "What we can", "Impact: what difference a charity makes.",
                        "Things to know", "We never rank charities by running costs.")));
    }

    // --- Save ---

    @ParameterizedTest
    @ValueSource(strings = {"/discover", "/discover/hidden-gems", "/discover/causes/animals", "/discover/search"})
    public void saveButtonsOnEveryDiscoverPage(String path) throws Exception {
        // charities.id 7 is saved, 8 isn't, and the third has no charities row so can't be saved
        List<CharityMarketSummary> charities = List.of(charity(1L, "Saved Charity", 7L),
                charity(2L, "Unsaved Charity", 8L), charity(3L, "No Charities Row"));
        when(marketIndexService.getIndex(any(), anyInt(), any())).thenAnswer(call -> Optional.of(
                new IndexResult(call.getArgument(0), "A list", "A description.", false, false, charities)));
        when(marketDataService.search(any())).thenReturn(charities);
        Charity saved = new Charity();
        saved.setId(7L);
        when(savedCharityService.savedCharities(1L)).thenReturn(List.of(saved));

        String page = mockMvc.perform(get(path).with(alice())).andReturn().getResponse().getContentAsString();
        String main = page.substring(page.indexOf("<main"), page.indexOf("</main>"));

        assertThat(main).containsSubsequence("Saved Charity", "★ Saved", "Unsaved Charity", "☆ Save", "No Charities Row");
        // the home page shows the charities once per box; every saved and unsaved one has a button, the third none
        int shown = count(main, "No Charities Row");
        assertThat(shown).isPositive();
        assertThat(count(main, "data-charity-id=")).isEqualTo(2 * shown);
        assertThat(count(main, "★ Saved")).isEqualTo(shown);
        assertThat(count(main, "☆ Save")).isEqualTo(shown);
        assertThat(page).contains("src=\"/js/save-charity.js\"");
        // the saved charities are looked up once per page, not once per row
        verify(savedCharityService, times(1)).savedCharities(1L);

        String charityPage = mockMvc.perform(get(path).with(charityAccount()))
                .andReturn().getResponse().getContentAsString();
        assertThat(charityPage).contains("Unsaved Charity")
                .doesNotContain("data-charity-id", "☆ Save", "save-charity.js");
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    // --- Old links ---

    @ParameterizedTest
    @ValueSource(strings = {
            "/markets|/discover",
            "/markets/indices/hidden-gems|/discover/hidden-gems",
            "/markets/indices/cause-religion|/discover/causes/faith",
            "/markets/indices/cause-armed-forces|/discover/causes/forces-and-veterans",
            "/markets/explore?category=ANIMALS&area=Bristol City|/discover/search?category=ANIMALS&area=Bristol%20City",
            "/markets/methodology|/discover/methodology"})
    public void oldMarketsUrlsRedirect(String fromAndTo) throws Exception {
        String[] parts = fromAndTo.split("\\|");

        mockMvc.perform(get(parts[0]).with(alice()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(parts[1]));
    }

    // --- On every Discover page ---

    @ParameterizedTest
    @ValueSource(strings = {"/discover", "/discover/hidden-gems", "/discover/for-you", "/discover/no-such-list",
            "/discover/causes/animals", "/discover/causes/no-such-cause", "/discover/search",
            "/discover/search?area=Atlantis", "/discover/methodology"})
    public void everyDiscoverPageHasAttributionAndNoMarketsWording(String path) throws Exception {
        when(marketIndexService.getIndex(any(), anyInt(), any())).thenAnswer(call -> Optional.of(
                new IndexResult(call.getArgument(0), "A list", "A description.", false, false,
                        List.of(bristolBees()))));
        when(marketIndexService.listIndices()).thenReturn(List.of(
                new IndexOverview("cause-animals", "Animals", "Animal charities.", 2)));
        when(marketDataService.search(any())).thenReturn(List.of(bristolBees()));
        when(marketMethodology.methodology()).thenReturn(methodology("£1,000 to £100,000"));

        String page = mockMvc.perform(get(path).with(alice()))
                .andExpect(content().string(containsString(ATTRIBUTION)))
                .andExpect(content().string(not(containsString("endorse"))))
                .andExpect(content().string(not(containsString("partner"))))
                .andReturn().getResponse().getContentAsString();
        String text = page.replaceAll("<[^>]+>", " ").toLowerCase(Locale.ROOT);

        assertThat(text).doesNotContain("markets", "index", "indices");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/discover", "/discover/hidden-gems", "/discover/causes/animals", "/discover/search",
            "/discover/methodology", "/markets"})
    public void loggedOutUsersAreRedirectedToLogin(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/okta"));
    }
}
