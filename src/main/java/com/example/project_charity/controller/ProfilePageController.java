package com.example.project_charity.controller;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.UserPreferences;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

// The logged-in user's own profile: balance and top-ups, what/who/where preferences and donation history
@Controller
public class ProfilePageController {

    // Same cap as the top-up API (UserController.AddPointsRequest)
    static final int MAX_TOP_UP = 10_000;

    private final UserRepository userRepository;
    private final UserService userService;
    private final TransactionService transactionService;
    private final CategoryPreferenceService preferenceService;
    private final OperatingAreaCatalog areaCatalog;

    public ProfilePageController(UserRepository userRepository, UserService userService,
                                 TransactionService transactionService, CategoryPreferenceService preferenceService,
                                 OperatingAreaCatalog areaCatalog) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.transactionService = transactionService;
        this.preferenceService = preferenceService;
        this.areaCatalog = areaCatalog;
    }

    @GetMapping("/profile")
    public String profile(@AuthenticationPrincipal OidcUser principal, Model model) {
        User me = currentUser(principal);
        model.addAttribute("user", me);
        model.addAttribute("points", me.getPoints() == null ? 0 : me.getPoints());
        model.addAttribute("categories", CharityCategory.values());
        model.addAttribute("beneficiaries", CharityBeneficiary.values());
        model.addAttribute("regions", areaCatalog.regions());
        model.addAttribute("localAuthorityGroups", areaCatalog.localAuthoritiesByGroup());
        model.addAttribute("countryGroups", areaCatalog.countriesByGroup());
        UserPreferences preferences = preferenceService.preferencesFor(me.getId());
        model.addAttribute("preferences", preferences);
        model.addAttribute("whereScope", whereScope(preferences));
        model.addAttribute("transactions", transactionService.donationsBy(me.getId()).stream()
                .map(UserController.DonationSummary::from).toList());
        model.addAttribute("maxTopUp", MAX_TOP_UP);
        return "profile/index";
    }

    @PostMapping("/profile/preferences")
    public String savePreferences(@AuthenticationPrincipal OidcUser principal,
                                  @RequestParam(name = "categories", required = false) List<CharityCategory> categories,
                                  @RequestParam(name = "beneficiaries", required = false) List<CharityBeneficiary> beneficiaries,
                                  @RequestParam(name = "areas", required = false) List<String> areas,
                                  RedirectAttributes redirect) {
        User me = currentUser(principal);
        try {
            preferenceService.setPreferences(me.getId(), orEmpty(categories), orEmpty(beneficiaries), orEmpty(areas));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", "Some of those areas aren't ones we know. Nothing was saved.");
            return "redirect:/profile";
        }
        redirect.addFlashAttribute("message", "Preferences saved");
        return "redirect:/profile";
    }

    @PostMapping("/profile/top-up")
    public String topUp(@AuthenticationPrincipal OidcUser principal,
                        @RequestParam(name = "amount", required = false) Integer amount,
                        RedirectAttributes redirect) {
        User me = currentUser(principal);
        if (amount == null || amount <= 0 || amount > MAX_TOP_UP) {
            redirect.addFlashAttribute("error", "Enter a whole number of points from 1 to " + MAX_TOP_UP);
            return "redirect:/profile";
        }
        userService.addPoints(me.getId(), amount);
        redirect.addFlashAttribute("message", "Added " + amount + " points");
        return "redirect:/profile";
    }

    // Which "Where" list the page opens on: Global only if every saved area is a country.
    // It's just a view; areas ticked in both lists are saved.
    private String whereScope(UserPreferences preferences) {
        boolean onlyCountries = !preferences.where().isEmpty()
                && preferences.where().stream().allMatch(areaCatalog::isCountry);
        return onlyCountries ? "global" : "uk";
    }

    // Spring passes null when no checkbox in a group is ticked
    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private User currentUser(OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
