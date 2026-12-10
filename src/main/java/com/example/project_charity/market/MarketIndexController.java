package com.example.project_charity.market;

import com.example.project_charity.market.MarketMethodology.Methodology;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.UserPreferences;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

/** Market indices (spec 04) and how they're measured. Login required, like the rest of /api. */
@RestController
@RequestMapping("/api/markets")
public class MarketIndexController {

    private final MarketIndexService service;
    private final MarketIndexCatalog catalog;
    private final MarketMethodology methodology;
    private final MarketIndexThresholds thresholds;
    private final UserRepository userRepository;
    private final CategoryPreferenceService preferences;

    public MarketIndexController(MarketIndexService service, MarketIndexCatalog catalog,
                                 MarketMethodology methodology, MarketIndexThresholds thresholds,
                                 UserRepository userRepository,
                                 CategoryPreferenceService preferences) {
        this.service = service;
        this.catalog = catalog;
        this.methodology = methodology;
        this.thresholds = thresholds;
        this.userRepository = userRepository;
        this.preferences = preferences;
    }

    @GetMapping("/indices")
    public List<IndexOverview> indices() {
        return service.listIndices();
    }

    /** limit: 1 to market.index.max-results (50), default 50. For You / Local Heroes use the user's preferences. */
    @GetMapping("/indices/{id}")
    public IndexResult index(@PathVariable String id, @RequestParam(required = false) Integer limit,
                             @AuthenticationPrincipal OidcUser principal) {
        int max = thresholds.getMaxResults();
        if (limit != null && (limit < 1 || limit > max)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and " + max);
        }
        boolean personal = catalog.find(id).map(MarketIndex::personal).orElse(false);
        Optional<UserPreferences> prefs = personal ? userPreferences(principal) : Optional.empty();
        return service.getIndex(id, limit == null ? max : limit, prefs).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No market index " + id));
    }

    @GetMapping("/methodology")
    public Methodology methodology() {
        return methodology.methodology();
    }

    /** A user account's saved preferences; empty for charity accounts (no users row). */
    private Optional<UserPreferences> userPreferences(OidcUser principal) {
        if (principal == null) {
            return Optional.empty();
        }
        return userRepository.findByAuth0Id(principal.getSubject())
                .map(user -> preferences.preferencesFor(user.getId()));
    }
}
