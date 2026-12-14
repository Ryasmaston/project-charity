package com.example.project_charity.controller;

import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.GiverTierThresholds;
import com.example.project_charity.service.GiverTierThresholds.Standing;
import com.example.project_charity.service.Milestone;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

// The logged-in user's giver tier and Getting started steps, for the home page to refresh its Getting started card
// after a donation or a new pie without reloading. Pages get the same thing as navStanding (NavModelAdvice).
@RestController
@RequiredArgsConstructor
public class GiverStandingController {

    private final UserRepository userRepository;
    private final GiverTierThresholds tierThresholds;

    public record StepResponse(String step, String label, String description, String href, boolean done) {
    }

    /** tier: a GiverTier name. tierLabel, tagline and cssClass are null below Bronze. */
    public record StandingResponse(String tier, String tierLabel, String tagline, String cssClass, String progress,
                                   String badgeTooltip, int stepsDone, List<StepResponse> steps) {
        static StandingResponse from(Standing s) {
            return new StandingResponse(s.tier().name(), s.tier().getLabel(), s.tier().getTagline(),
                    s.tier().getCssClass(), s.progress(),
                    s.badgeTooltip(), s.stepsDone(),
                    s.steps().stream().map(st -> new StepResponse(st.step().name(), st.step().getLabel(),
                            st.step().getDescription(), st.step().getHref(), st.done())).toList());
        }
    }

    @GetMapping("/api/users/me/standing")
    public StandingResponse standing(@AuthenticationPrincipal OidcUser principal) {
        Long userId = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"))
                .getId();
        return StandingResponse.from(tierThresholds.standingFor(userRepository.totalGivenPence(userId),
                Milestone.fromNames(userRepository.milestoneNames(userId))));
    }
}
