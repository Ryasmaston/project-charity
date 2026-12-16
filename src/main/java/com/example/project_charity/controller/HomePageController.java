package com.example.project_charity.controller;

import com.example.project_charity.market.CharityMarketSummary;
import com.example.project_charity.market.IndexResult;
import com.example.project_charity.market.MarketIndexService;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.UserPreferences;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

// The home page. Most of its content is loaded by its own JS; this mapping exists so the shared header gets its model
// (see NavModelAdvice), which Spring's built-in welcome page wouldn't give it. Recommended charities are rendered here.
@Controller
public class HomePageController {

    private static final int RECOMMENDED = 3;

    private final UserRepository userRepository;
    private final CategoryPreferenceService preferences;
    private final MarketIndexService marketIndexService;
    private final SavedCharityService savedCharityService;

    // Experimental: shows "Describe a pie" in Your pies (PieGeneratorController)
    @Value("${pie-generator.enabled:false}")
    private boolean pieGeneratorEnabled;

    public HomePageController(UserRepository userRepository, CategoryPreferenceService preferences,
                              MarketIndexService marketIndexService, SavedCharityService savedCharityService) {
        this.userRepository = userRepository;
        this.preferences = preferences;
        this.marketIndexService = marketIndexService;
        this.savedCharityService = savedCharityService;
    }

    @GetMapping("/")
    public String home(@AuthenticationPrincipal OidcUser principal, Model model) {
        // Charity accounts go straight to their dashboard: the home page is for givers
        if (principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> AccountRoleResolver.ROLE_CHARITY.equals(a.getAuthority()))) {
            return "redirect:/dashboard";
        }
        // Recommended charities are for user accounts only (navUser): charity and pending accounts can't save
        boolean userAccount = principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> AccountRoleResolver.ROLE_USER.equals(a.getAuthority()));
        if (userAccount) {
            userRepository.findByAuth0Id(principal.getSubject()).ifPresent(user -> recommend(user, model));
        }
        model.addAttribute("pieGenerator", pieGeneratorEnabled);
        return "index";
    }

    /** The first three of today's For You, topped up from today's Hidden Gems without repeats. */
    private void recommend(User user, Model model) {
        Optional<UserPreferences> prefs = Optional.ofNullable(preferences.preferencesFor(user.getId()));
        Optional<IndexResult> result = marketIndexService.getIndex("for-you", RECOMMENDED, prefs);
        if (result.map(IndexResult::needsPreferences).orElse(false)) {
            model.addAttribute("needsCauses", true);
            return;
        }
        List<CharityMarketSummary> forYou = new ArrayList<>(result.map(IndexResult::charities).orElse(List.of()));
        if (forYou.size() < RECOMMENDED) {
            // For You has at most 2 here, so 3 Hidden Gems always leave enough that aren't already shown
            Set<Long> shown = forYou.stream().map(CharityMarketSummary::registeredNumber).collect(Collectors.toSet());
            marketIndexService.getIndex("hidden-gems", RECOMMENDED, prefs).stream()
                    .flatMap(gems -> gems.charities().stream())
                    .filter(charity -> !shown.contains(charity.registeredNumber()))
                    .limit(RECOMMENDED - forYou.size())
                    .forEach(forYou::add);
        }
        Set<Long> savedIds = savedCharityService.savedCharities(user.getId()).stream()
                .map(Charity::getId).collect(Collectors.toSet());
        model.addAttribute("recommended", forYou.stream().map(charity -> MarketCharityRow.from(charity, savedIds)).toList());
    }
}
