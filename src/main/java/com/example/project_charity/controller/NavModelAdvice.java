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
        PiesPageController.class
})
@RequiredArgsConstructor
public class NavModelAdvice {

    private final UserRepository userRepository;

    // The points badge: only user accounts have points to spend. Null hides the badge.
    @ModelAttribute("navPoints")
    public Integer navPoints(@AuthenticationPrincipal OidcUser principal) {
        if (principal == null || principal.getAuthorities().stream()
                .noneMatch(a -> AccountRoleResolver.ROLE_USER.equals(a.getAuthority()))) {
            return null;
        }
        return userRepository.findByAuth0Id(principal.getSubject()).map(User::getPoints).orElse(null);
    }
}
