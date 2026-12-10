package com.example.project_charity.controller;

import com.example.project_charity.market.IndexOverview;
import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketIndex;
import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.market.MarketIndexCatalog;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.MarketView;
import com.example.project_charity.service.UserPreferences;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The Markets pages: home (the indices), one page per index, and community activity (donations in this app). */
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

    public MarketsPageController(MarketService marketService, MarketIndexService marketIndexService,
                                 MarketIndexCatalog catalog, UserRepository userRepository,
                                 CategoryPreferenceService preferences) {
        this.marketService = marketService;
        this.marketIndexService = marketIndexService;
        this.catalog = catalog;
        this.userRepository = userRepository;
        this.preferences = preferences;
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
