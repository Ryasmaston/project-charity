package com.example.project_charity.controller;

import com.example.project_charity.market.IndexOverview;
import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketDataService;
import com.example.project_charity.market.MarketFilter;
import com.example.project_charity.market.MarketIndex;
import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.market.MarketIndexCatalog;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.market.MarketMethodology;
import com.example.project_charity.market.MarketSort;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.MarketView;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.UserPreferences;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The Markets pages: home (the indices), one page per index, Explore (search every charity), "How we measure
 * this" (the methodology) and community activity (donations in this app).
 */
@Controller
public class MarketsPageController {

    static final int PAGE_LIMIT = 10;
    static final int INDEX_LIMIT = 50;

    /** Indices whose order is the daily rotation, so their page says the list is shuffled daily. */
    private static final Set<Kind> ROTATING = Set.of(Kind.HIDDEN_GEMS, Kind.LOCAL_HEROES, Kind.WELL_RUN);

    private final MarketService marketService;
    private final MarketIndexService marketIndexService;
    private final MarketIndexCatalog catalog;
    private final UserRepository userRepository;
    private final CategoryPreferenceService preferences;
    private final MarketDataService marketDataService;
    private final MarketMethodology methodology;
    /** The Explore page's area dropdown: option group label to areas. */
    private final Map<String, List<OperatingArea>> areaGroups;

    public MarketsPageController(MarketService marketService, MarketIndexService marketIndexService,
                                 MarketIndexCatalog catalog, UserRepository userRepository,
                                 CategoryPreferenceService preferences, MarketDataService marketDataService,
                                 MarketMethodology methodology, OperatingAreaCatalog areas) {
        this.marketService = marketService;
        this.marketIndexService = marketIndexService;
        this.catalog = catalog;
        this.userRepository = userRepository;
        this.preferences = preferences;
        this.marketDataService = marketDataService;
        this.methodology = methodology;
        this.areaGroups = areaGroups(areas);
    }

    @GetMapping("/markets")
    public String markets(@AuthenticationPrincipal OidcUser principal, Model model) {
        List<MarketIndexCard> cards = marketIndexService.listIndices().stream().map(MarketsPageController::card).toList();
        model.addAttribute("featuredCards", cards.stream().filter(card -> !isCause(card.id())).toList());
        model.addAttribute("causeCards", cards.stream().filter(card -> isCause(card.id())).toList());
        // Personal cards are for user accounts only: charity and pending accounts have no users row
        model.addAttribute("personalCards", userPreferences(principal)
                .map(prefs -> catalog.all().stream()
                        .filter(MarketIndex::personal)
                        .map(index -> new MarketIndexCard(index.id(), index.name(), index.description(), null,
                                index.needsPreferences(prefs)))
                        .toList())
                .orElse(List.of()));
        return "markets/index";
    }

    // An unknown ?view= (e.g. edited in the address bar) shows Popular rather than an error page.
    @GetMapping("/markets/community")
    public String community(@RequestParam(required = false) String view, Model model) {
        MarketView marketView = MarketView.parse(view).orElse(MarketView.POPULAR);
        model.addAttribute("view", marketView.param());
        model.addAttribute("charities", switch (marketView) {
            case POPULAR -> marketService.getPopular(PAGE_LIMIT);
            case RISING -> marketService.getRising(PAGE_LIMIT);
        });
        return "markets/community";
    }

    @GetMapping("/markets/indices/{id}")
    public String index(@PathVariable String id, @AuthenticationPrincipal OidcUser principal, Model model,
                        HttpServletResponse response) {
        Optional<MarketIndex> index = catalog.find(id);
        if (index.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return "markets/not-found";
        }
        Optional<UserPreferences> prefs = index.get().personal() ? userPreferences(principal) : Optional.empty();
        IndexResult result = marketIndexService.getIndex(id, INDEX_LIMIT, prefs).orElseThrow();
        model.addAttribute("index", result);
        model.addAttribute("rows", result.charities().stream().map(MarketCharityRow::from).toList());
        model.addAttribute("rotating", ROTATING.contains(index.get().kind()));
        // Charity and pending accounts can't save preferences, so personal lists send them back to /markets
        model.addAttribute("donorAccount", prefs.isPresent());
        return "markets/index-page";
    }

    // Bad input (e.g. letters in an income) shows a message on the page rather than an error page.
    @GetMapping("/markets/explore")
    public String explore(@ModelAttribute("form") ExploreForm form, Model model) {
        model.addAttribute("categories", CharityCategory.values());
        model.addAttribute("beneficiaries", CharityBeneficiary.values());
        model.addAttribute("areaGroups", areaGroups);
        model.addAttribute("sorts", MarketSort.values());
        try {
            MarketFilter filter = filter(form);
            model.addAttribute("rows", marketDataService.search(filter).stream().map(MarketCharityRow::from).toList());
        } catch (InvalidExploreInput e) {
            model.addAttribute("error", e.getMessage());
        }
        return "markets/explore";
    }

    @GetMapping("/markets/methodology")
    public String methodology(Model model) {
        model.addAttribute("methodology", methodology.methodology());
        return "markets/methodology";
    }

    private MarketFilter filter(ExploreForm form) {
        Long minIncome = income(form.minIncome());
        Long maxIncome = income(form.maxIncome());
        if (minIncome != null && maxIncome != null && minIncome > maxIncome) {
            throw new InvalidExploreInput("Min income can't be more than max income.");
        }
        return MarketFilter.builder()
                .categories(blank(form.category()) ? null : Set.of(enumValue(CharityCategory.class, form.category())))
                .beneficiaries(blank(form.beneficiary()) ? null
                        : Set.of(enumValue(CharityBeneficiary.class, form.beneficiary())))
                .areas(blank(form.area()) ? null
                        : Set.of(marketDataService.area(form.area()).orElseThrow(InvalidExploreInput::unrecognised)))
                .minIncome(minIncome)
                .maxIncome(maxIncome)
                .sort(blank(form.sort()) ? null
                        : MarketSort.parse(form.sort()).orElseThrow(InvalidExploreInput::unrecognised))
                .classicOnly(!Boolean.TRUE.equals(form.includeNonClassic()))
                .inGoodStandingOnly(!Boolean.TRUE.equals(form.includeNotInGoodStanding()))
                .limit(INDEX_LIMIT)
                .build();
    }

    private static Long income(String value) {
        if (blank(value)) {
            return null;
        }
        try {
            long pounds = Long.parseLong(value.trim());
            if (pounds >= 0) {
                return pounds;
            }
        } catch (NumberFormatException e) {
            // falls through to the message below
        }
        throw new InvalidExploreInput("Income must be a whole number of pounds, 0 or more.");
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw InvalidExploreInput.unrecognised();
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** A message for the Explore page explaining what's wrong with the filters. */
    private static class InvalidExploreInput extends RuntimeException {
        InvalidExploreInput(String message) {
            super(message);
        }

        // Only possible by editing the URL: the form offers lists to choose from
        static InvalidExploreInput unrecognised() {
            return new InvalidExploreInput("Some filters weren't recognised. Please choose from the lists.");
        }
    }

    private static Map<String, List<OperatingArea>> areaGroups(OperatingAreaCatalog areas) {
        Map<String, List<OperatingArea>> groups = new LinkedHashMap<>();
        groups.put("Regions", areas.regions());
        areas.localAuthoritiesByGroup().forEach((nation, list) -> groups.put("Local authorities: " + nation, list));
        areas.countriesByGroup().forEach((continent, list) -> groups.put("Countries: " + continent, list));
        return groups;
    }

    private static MarketIndexCard card(IndexOverview overview) {
        return new MarketIndexCard(overview.id(), overview.name(), overview.description(),
                MarketFormat.charityCount(overview.charityCount()), false);
    }

    private boolean isCause(String id) {
        return catalog.find(id).map(index -> index.kind() == Kind.CAUSE).orElse(false);
    }

    /** A user account's saved preferences; empty for charity and pending accounts (no users row). */
    private Optional<UserPreferences> userPreferences(OidcUser principal) {
        if (principal == null) {
            return Optional.empty();
        }
        return userRepository.findByAuth0Id(principal.getSubject())
                .map(user -> preferences.preferencesFor(user.getId()));
    }
}
