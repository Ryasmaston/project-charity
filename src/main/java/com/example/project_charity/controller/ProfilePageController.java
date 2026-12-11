package com.example.project_charity.controller;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.Money;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.ScheduleTargetOption;
import com.example.project_charity.service.ScheduledDonationService;
import com.example.project_charity.service.UserPreferences;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

// The logged-in user's own profile: balance and top-ups, saved charities, what/who/where preferences and donation history
@Controller
public class ProfilePageController {

    // In pence (£100): the same cap as the top-up API (UserController.TopUpRequest)
    static final int MAX_TOP_UP = 10_000;

    // The preferences form's "from" value on the welcome page, and the home page notice after saving there
    static final String WELCOME = "welcome";
    static final String WELCOME_SAVED = "Thanks! We'll use these to suggest charities for you.";

    private final UserRepository userRepository;
    private final UserService userService;
    private final TransactionService transactionService;
    private final CategoryPreferenceService preferenceService;
    private final OperatingAreaCatalog areaCatalog;
    private final ScheduledDonationService scheduledDonationService;
    private final SavedCharityService savedCharityService;

    public ProfilePageController(UserRepository userRepository, UserService userService,
                                 TransactionService transactionService, CategoryPreferenceService preferenceService,
                                 OperatingAreaCatalog areaCatalog, ScheduledDonationService scheduledDonationService,
                                 SavedCharityService savedCharityService) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.transactionService = transactionService;
        this.preferenceService = preferenceService;
        this.areaCatalog = areaCatalog;
        this.scheduledDonationService = scheduledDonationService;
        this.savedCharityService = savedCharityService;
    }

    @GetMapping("/profile")
    // ?schedule=pie:5 (the Schedule buttons on pies and charities) picks what the new schedule form pays into
    public String profile(@AuthenticationPrincipal OidcUser principal,
                          @RequestParam(name = "schedule", required = false) String schedule, Model model) {
        User me = currentUser(principal);
        model.addAttribute("user", me);
        model.addAttribute("balancePence", me.getBalancePence() == null ? 0 : me.getBalancePence());
        addPreferenceModel(me, model);
        model.addAttribute("transactions", transactionService.donationsBy(me.getId()).stream()
                .map(UserController.DonationSummary::from).toList());
        model.addAttribute("maxTopUp", MAX_TOP_UP);
        model.addAttribute("savedCharities", savedCharityService.savedCharities(me.getId()));
        addScheduleModel(me, schedule, model);
        return "profile/index";
    }

    // First login: right after choosing "I want to donate", a new user is sent here to pick causes (or skip).
    // The same form as the profile's "Causes you care about" (fragments/preferences.html).
    @GetMapping("/welcome")
    public String welcome(@AuthenticationPrincipal OidcUser principal, Model model) {
        User me = currentUser(principal);
        model.addAttribute("user", me);
        addPreferenceModel(me, model);
        return "welcome";
    }

    // from: which page sent the form. Only "welcome" changes where it goes next, so this can't redirect elsewhere.
    @PostMapping("/profile/preferences")
    public String savePreferences(@AuthenticationPrincipal OidcUser principal,
                                  @RequestParam(name = "categories", required = false) List<CharityCategory> categories,
                                  @RequestParam(name = "beneficiaries", required = false) List<CharityBeneficiary> beneficiaries,
                                  @RequestParam(name = "areas", required = false) List<String> areas,
                                  @RequestParam(name = "from", required = false) String from,
                                  RedirectAttributes redirect) {
        boolean fromWelcome = WELCOME.equals(from);
        User me = currentUser(principal);
        try {
            preferenceService.setPreferences(me.getId(), orEmpty(categories), orEmpty(beneficiaries), orEmpty(areas));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", "Some of those areas aren't ones we know. Nothing was saved.");
            return fromWelcome ? "redirect:/welcome" : "redirect:/profile";
        }
        if (fromWelcome) {
            redirect.addFlashAttribute("notice", WELCOME_SAVED);
            return "redirect:/";
        }
        redirect.addFlashAttribute("message", "Preferences saved");
        return "redirect:/profile";
    }

    // The Remove button in the "Saved charities" section (saving is done from a charity's own page)
    @PostMapping("/profile/saved-charities/{charityId}/delete")
    public String unsaveCharity(@AuthenticationPrincipal OidcUser principal, @PathVariable Long charityId,
                                RedirectAttributes redirect) {
        savedCharityService.unsave(currentUser(principal).getId(), charityId);
        redirect.addFlashAttribute("message", "Removed from your saved charities");
        return "redirect:/profile#saved";
    }

    @PostMapping("/profile/top-up")
    public String topUp(@AuthenticationPrincipal OidcUser principal,
                        @RequestParam(name = "amount", required = false) BigDecimal amount,
                        RedirectAttributes redirect) {
        User me = currentUser(principal);
        // The form takes pounds; the balance is kept in pence
        Integer pence = Money.toPence(amount);
        if (pence == null || pence <= 0 || pence > MAX_TOP_UP) {
            redirect.addFlashAttribute("error", "Enter an amount from £0.01 to " + Money.format(MAX_TOP_UP));
            return "redirect:/profile";
        }
        userService.topUp(me.getId(), pence);
        redirect.addFlashAttribute("message", "Added " + Money.format(pence) + " to your balance");
        return "redirect:/profile";
    }

    // The "Scheduled donations" section: the user's schedules and the form for a new one
    private void addScheduleModel(User me, String schedule, Model model) {
        // Charities listed: the user's usual ones plus any charity the Schedule button asked for
        Long preselectedCharityId = ScheduleTargetOption.parse(schedule)
                .filter(t -> t.type() == ScheduleTargetType.CHARITY)
                .map(ScheduleTargetOption.Target::id).orElse(null);
        List<ScheduleTargetOption> targets = scheduledDonationService.targetOptions(me.getId(), preselectedCharityId);
        model.addAttribute("schedules", scheduledDonationService.summariesFor(me.getId()));
        model.addAttribute("schedulePies", targets.stream().filter(t -> t.group().equals(ScheduleTargetOption.PIES)).toList());
        model.addAttribute("scheduleCharities", targets.stream().filter(t -> t.group().equals(ScheduleTargetOption.CHARITIES)).toList());
        // Only preselect something that's really in the list (and can be picked)
        model.addAttribute("scheduleTarget", targets.stream()
                .filter(t -> !t.disabled() && t.value().equals(schedule))
                .map(ScheduleTargetOption::value).findFirst().orElse(null));
        // The first payment date's picker: tomorrow by default, up to a year ahead
        model.addAttribute("scheduleEarliestStart", scheduledDonationService.earliestStart());
        model.addAttribute("scheduleLatestStart", scheduledDonationService.latestStart());
        model.addAttribute("maxScheduleAmount", ScheduledDonationService.MAX_AMOUNT);
        model.addAttribute("maxActiveSchedules", ScheduledDonationService.MAX_ACTIVE_SCHEDULES);
    }

    // What the preferences form needs (fragments/preferences.html), on the profile and welcome pages
    private void addPreferenceModel(User me, Model model) {
        model.addAttribute("categories", CharityCategory.values());
        model.addAttribute("beneficiaries", CharityBeneficiary.values());
        model.addAttribute("regions", areaCatalog.regions());
        model.addAttribute("localAuthorityGroups", areaCatalog.localAuthoritiesByGroup());
        model.addAttribute("countryGroups", areaCatalog.countriesByGroup());
        UserPreferences preferences = preferenceService.preferencesFor(me.getId());
        model.addAttribute("preferences", preferences);
        model.addAttribute("whereScope", whereScope(preferences));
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
