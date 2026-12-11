package com.example.project_charity.controller;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import lombok.RequiredArgsConstructor;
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
        ProfilePageController.class
})
@RequiredArgsConstructor
public class NavModelAdvice {

    private final UserRepository userRepository;

    // User accounts get the Profile link and the balance badge; charity and pending accounts get neither
    @ModelAttribute("navUser")
    public boolean navUser(@AuthenticationPrincipal OidcUser principal) {
        return isUser(principal);
    }

    // The balance badge. Null hides it.
    @ModelAttribute("navBalancePence")
    public Integer navBalancePence(@AuthenticationPrincipal OidcUser principal) {
        if (!isUser(principal)) {
            return null;
        }
        return userRepository.findByAuth0Id(principal.getSubject()).map(User::getBalancePence).orElse(null);
    }

    private static boolean isUser(OidcUser principal) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> AccountRoleResolver.ROLE_USER.equals(a.getAuthority()));
    }
}
