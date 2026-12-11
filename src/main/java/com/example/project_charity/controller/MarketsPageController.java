package com.example.project_charity.controller;

import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketDataService;
import com.example.project_charity.market.MarketFilter;
import com.example.project_charity.market.MarketIndex;
import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.market.MarketIndexCatalog;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.market.MarketMethodology;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.UserPreferences;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The Discover pages: home (a box per list, and the causes), one page per list, one page per cause, Advanced
 * search and "How we measure this" (the methodology). The old /markets URLs redirect here.
 */
@Controller
public class MarketsPageController {

    static final int INDEX_LIMIT = 50;
    /** Charities in each box on the Discover home. */
    static final int BOX_LIMIT = 5;

    /** The Discover home's boxes, in order. Personal lists are only shown to user accounts. */
    private static final List<String> PERSONAL_BOXES = List.of("for-you", "local-heroes");
    private static final List<String> PUBLIC_BOXES = List.of("hidden-gems", "small-and-growing");

    /** Lists whose order is the daily rotation, so their page says the list is shuffled daily. */
    private static final Set<Kind> ROTATING = Set.of(Kind.HIDDEN_GEMS, Kind.LOCAL_HEROES);

    private final MarketIndexService marketIndexService;
    private final MarketIndexCatalog catalog;
    private final UserRepository userRepository;
    private final CategoryPreferenceService preferences;
    private final MarketDataService marketDataService;
    private final MarketMethodology methodology;
    private final SavedCharityService savedCharityService;
    /** The search page's area dropdown: option group label to areas. */
    private final Map<String, List<OperatingArea>> areaGroups;

    public MarketsPageController(MarketIndexService marketIndexService, MarketIndexCatalog catalog,
                                 UserRepository userRepository, CategoryPreferenceService preferences,
                                 MarketDataService marketDataService, MarketMethodology methodology,
                                 OperatingAreaCatalog areas, SavedCharityService savedCharityService) {
        this.marketIndexService = marketIndexService;
        this.catalog = catalog;
        this.userRepository = userRepository;
        this.preferences = preferences;
        this.marketDataService = marketDataService;
        this.methodology = methodology;
        this.savedCharityService = savedCharityService;
        this.areaGroups = areaGroups(areas);
    }

    @GetMapping("/discover")
    public String discover(@AuthenticationPrincipal OidcUser principal, Model model) {
        // Personal boxes are for user accounts only: charity and pending accounts have no users row
        Optional<User> user = user(principal);
        Optional<UserPreferences> prefs = userPreferences(user);
        List<String> ids = prefs.isPresent()
                ? Stream.concat(PERSONAL_BOXES.stream(), PUBLIC_BOXES.stream()).toList()
                : PUBLIC_BOXES;
        Set<Long> savedIds = savedIds(user);
        model.addAttribute("boxes", ids.stream()
                .flatMap(id -> marketIndexService.getIndex(id, BOX_LIMIT, prefs).stream())
                .map(result -> new MarketIndexCard(result.id(), result.name(), result.description(),
                        rows(result, savedIds), result.needsPreferences()))
                .toList());
        // cause slug to name, for the cause bubbles
        Map<String, String> causes = new LinkedHashMap<>();
        catalog.all().stream().filter(index -> index.kind() == Kind.CAUSE)
                .forEach(index -> causes.put(MarketIndexCatalog.causeSlug(index.category()), index.name()));
        model.addAttribute("causes", causes);
        return "discover/home";
    }

    @GetMapping("/discover/{listId}")
    public String list(@PathVariable String listId, @AuthenticationPrincipal OidcUser principal, Model model,
                       HttpServletResponse response) {
        // Cause lists have their own pages under /discover/causes
        Optional<MarketIndex> index = catalog.find(listId).filter(found -> found.kind() != Kind.CAUSE);
        if (index.isEmpty()) {
            return notFound(response);
        }
        Optional<User> user = user(principal);
        Optional<UserPreferences> prefs = index.get().personal() ? userPreferences(user) : Optional.empty();
        IndexResult result = marketIndexService.getIndex(listId, INDEX_LIMIT, prefs).orElseThrow();
        model.addAttribute("list", result);
        model.addAttribute("rows", rows(result, savedIds(user)));
        model.addAttribute("rotating", ROTATING.contains(index.get().kind()));
        // Charity and pending accounts can't save preferences, so personal lists send them back to /discover
        model.addAttribute("donorAccount", prefs.isPresent());
        return "discover/list";
    }

    @GetMapping("/discover/causes/{cause}")
    public String cause(@PathVariable String cause, @AuthenticationPrincipal OidcUser principal, Model model,
                        HttpServletResponse response) {
        Optional<MarketIndex> index = catalog.findCause(cause);
        if (index.isEmpty()) {
            return notFound(response);
        }
        String id = index.get().id();
        model.addAttribute("cause", index.get());
        model.addAttribute("count", marketIndexService.listIndices().stream()
                .filter(overview -> overview.id().equals(id))
                .findFirst()
                .map(overview -> MarketFormat.charityCount(overview.charityCount()))
                .orElse(null));
        model.addAttribute("rows", rows(marketIndexService.getIndex(id, INDEX_LIMIT, Optional.empty()).orElseThrow(),
                savedIds(user(principal))));
        return "discover/cause";
    }

    // Bad input (only possible by editing the URL) shows a message on the page rather than an error page.
    @GetMapping("/discover/search")
    public String search(@ModelAttribute("form") SearchForm form, @AuthenticationPrincipal OidcUser principal,
                         Model model) {
        // the Discover causes, by short name, in the grid's order
        model.addAttribute("categories", catalog.all().stream().filter(index -> index.kind() == Kind.CAUSE).toList());
        model.addAttribute("beneficiaries", CharityBeneficiary.values());
        model.addAttribute("areaGroups", areaGroups);
        MarketFilter filter;
        try {
            filter = filter(form);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", "Some filters weren't recognised. Please choose from the lists.");
            return "discover/search";
        }
        Set<Long> savedIds = savedIds(user(principal));
        model.addAttribute("rows", marketDataService.search(filter).stream()
                .map(charity -> MarketCharityRow.from(charity, savedIds)).toList());
        return "discover/search";
    }

    @GetMapping("/discover/methodology")
    public String methodology(Model model) {
        model.addAttribute("methodology", methodology.methodology());
        return "discover/methodology";
    }

    // --- The old Markets URLs ---

    @GetMapping("/markets")
    public String oldHome() {
        return "redirect:/discover";
    }

    @GetMapping("/markets/indices/{id}")
    public String oldList(@PathVariable String id) {
        String path = catalog.find(id).filter(index -> index.kind() == Kind.CAUSE)
                .map(index -> "/discover/causes/" + MarketIndexCatalog.causeSlug(index.category()))
                .orElseGet(() -> UriComponentsBuilder.fromPath("/discover/{id}").buildAndExpand(id).encode()
                        .toUriString());
        return "redirect:" + path;
    }

    @GetMapping("/markets/explore")
    public String oldExplore(HttpServletRequest request) {
        String query = request.getQueryString();
        return "redirect:/discover/search" + (query == null ? "" : "?" + query);
    }

    @GetMapping("/markets/methodology")
    public String oldMethodology() {
        return "redirect:/discover/methodology";
    }

    private static String notFound(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        return "discover/not-found";
    }

    private static List<MarketCharityRow> rows(IndexResult result, Set<Long> savedIds) {
        return result.charities().stream().map(charity -> MarketCharityRow.from(charity, savedIds)).toList();
    }

    /** Throws IllegalArgumentException for a value the form doesn't offer. */
    private MarketFilter filter(SearchForm form) {
        return MarketFilter.builder()
                .categories(blank(form.category()) ? null : Set.of(cause(form.category())))
                .beneficiaries(blank(form.beneficiary()) ? null
                        : Set.of(enumValue(CharityBeneficiary.class, form.beneficiary())))
                .areas(blank(form.area()) ? null
                        : Set.of(marketDataService.area(form.area()).orElseThrow(IllegalArgumentException::new)))
                .limit(INDEX_LIMIT)
                .build();
    }

    /** A category the Cause dropdown offers; GENERAL and OTHER aren't causes. */
    private CharityCategory cause(String value) {
        CharityCategory category = enumValue(CharityCategory.class, value);
        if (catalog.all().stream().noneMatch(index -> index.kind() == Kind.CAUSE && index.category() == category)) {
            throw new IllegalArgumentException("Not a cause: " + value);
        }
        return category;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static Map<String, List<OperatingArea>> areaGroups(OperatingAreaCatalog areas) {
        Map<String, List<OperatingArea>> groups = new LinkedHashMap<>();
        groups.put("Regions", areas.regions());
        areas.localAuthoritiesByGroup().forEach((nation, list) -> groups.put("Local authorities: " + nation, list));
        areas.countriesByGroup().forEach((continent, list) -> groups.put("Countries: " + continent, list));
        return groups;
    }

    /** The user account's users row, looked up once per page; empty for charity and pending accounts. */
    private Optional<User> user(OidcUser principal) {
        return principal == null ? Optional.empty() : userRepository.findByAuth0Id(principal.getSubject());
    }

    /** The charities.id of every charity a user account has saved, looked up once per page; empty for others. */
    private Set<Long> savedIds(Optional<User> user) {
        return user.map(found -> savedCharityService.savedCharities(found.getId()).stream()
                        .map(Charity::getId).collect(Collectors.toSet()))
                .orElse(Set.of());
    }

    /** A user account's saved preferences; empty for charity and pending accounts (no users row). */
    private Optional<UserPreferences> userPreferences(Optional<User> user) {
        return user.map(found -> preferences.preferencesFor(found.getId()));
    }
}
