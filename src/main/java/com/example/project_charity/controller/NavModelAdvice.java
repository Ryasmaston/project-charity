package com.example.project_charity.controller;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.GiverTierThresholds;
import com.example.project_charity.service.Milestone;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

// Puts what the shared site header (templates/fragments/nav.html) needs into the model of every page.
// Only page controllers are listed, so API calls don't pay for the extra lookup: add new page controllers here.
@ControllerAdvice(assignableTypes = {
        HomePageController.class,
        CharitiesPageController.class,
        MarketsPageController.class,
        PiesPageController.class,
        ProfilePageController.class,
        CharityDashboardController.class,
        AccountPageController.class,
        GivingPageController.class,
        AboutPageController.class
})
@RequiredArgsConstructor
public class NavModelAdvice {

    private final UserRepository userRepository;
    // Optional so page tests (which load this advice but not every component) get the default thresholds
    private final ObjectProvider<GiverTierThresholds> tierThresholds;

    // User accounts get the Profile link and the balance badge; charity and pending accounts get neither
    @ModelAttribute("navUser")
    public boolean navUser(@AuthenticationPrincipal OidcUser principal) {
        return isUser(principal);
    }

    // Accounts that haven't chosen a type yet see only the account type question on the home page (no header),
    // so they finish setting up before going anywhere else
    @ModelAttribute("navPending")
    public boolean navPending(@AuthenticationPrincipal OidcUser principal) {
        return hasRole(principal, AccountRoleResolver.ROLE_PENDING);
    }

    // Charity accounts get the Dashboard link
    @ModelAttribute("navCharity")
    public boolean navCharity(@AuthenticationPrincipal OidcUser principal) {
        return hasRole(principal, AccountRoleResolver.ROLE_CHARITY);
    }

    // The balance badge. Null hides it.
    @ModelAttribute("navBalancePence")
    public Integer navBalancePence(@AuthenticationPrincipal OidcUser principal) {
        if (!isUser(principal)) {
            return null;
        }
        return userRepository.findByAuth0Id(principal.getSubject()).map(User::getBalancePence).orElse(null);
    }

    // The giver tier ring around the balance badge, from what the user has given and done (GiverTierThresholds).
    // Null for no badge.
    @ModelAttribute("navStanding")
    public GiverTierThresholds.Standing navStanding(@AuthenticationPrincipal OidcUser principal) {
        if (!isUser(principal)) {
            return null;
        }
        return userRepository.findByAuth0Id(principal.getSubject())
                .map(user -> tierThresholds.getIfAvailable(GiverTierThresholds::new)
                        .standingFor(userRepository.totalGivenPence(user.getId()),
                                Milestone.fromNames(userRepository.milestoneNames(user.getId()))))
                .orElse(null);
    }

    private static boolean isUser(OidcUser principal) {
        return hasRole(principal, AccountRoleResolver.ROLE_USER);
    }

    private static boolean hasRole(OidcUser principal, String role) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }
}
