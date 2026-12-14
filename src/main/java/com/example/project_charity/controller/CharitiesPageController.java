package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityLogo;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CharityLogoService;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
import com.example.project_charity.service.CharitySocialService;
import com.example.project_charity.service.SavedCharityService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

@Controller
public class CharitiesPageController {

    private final CharityRepository charityRepository;
    private final CharityProfileService charityProfileService;
    private final UserRepository userRepository;
    private final SavedCharityService savedCharityService;
    private final CharitySocialService charitySocialService;
    private final CharityLogoService charityLogoService;

    public CharitiesPageController(CharityProfileService charityProfileService, CharityRepository charityRepository,
                                   UserRepository userRepository, SavedCharityService savedCharityService,
                                   CharitySocialService charitySocialService, CharityLogoService charityLogoService) {
        this.charityProfileService = charityProfileService;
        this.charityRepository = charityRepository;
        this.userRepository = userRepository;
        this.savedCharityService = savedCharityService;
        this.charitySocialService = charitySocialService;
        this.charityLogoService = charityLogoService;
    }

    // The account a charity on the register has with us, if it signed up: just what the donate form needs (no auth0Id)
    public record RegisteredCharity(Long id, String name) {}

    static final String NO_RANDOM_CHARITY = "We couldn't pick a random charity just now. Please try again shortly.";

    // The "random charity" button on the home page: any classic charity on the register, with or without an account here
    @GetMapping("/charities/random")
    public String randomCharity(RedirectAttributes redirect) {
        OptionalLong number = charityProfileService.randomClassicCharity();
        if (number.isEmpty()) {
            redirect.addFlashAttribute("message", NO_RANDOM_CHARITY);
            return "redirect:/";
        }
        return "redirect:/charities/" + number.getAsLong();
    }

    @GetMapping("/charities/{registeredNumber:\\d+}")
    public String showCharity(@AuthenticationPrincipal OidcUser principal, @PathVariable long registeredNumber,
                              Model model) {
        CharityProfile profile = charityProfileService.findClassicCharity(registeredNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("charity", profile);
        // "Latest posts": Facebook (set on the dashboard, or found on the charity's website) and a Curator.io feed
        model.addAttribute("social", charitySocialService.feedFor(registeredNumber, profile.website()));
        // Set when the charity is in our charities table, so users can save it and schedule donations to it
        Long platformCharityId = charityRepository.findByCharityNumber(registeredNumber)
                .map(Charity::getId).orElse(null);
        model.addAttribute("platformCharityId", platformCharityId);
        // Whether the Save button starts as "Saved" (only user accounts have saved charities)
        model.addAttribute("saved", platformCharityId != null && principal != null
                && userRepository.findByAuth0Id(principal.getSubject())
                        .map(User::getId)
                        .map(userId -> savedCharityService.isSaved(userId, platformCharityId))
                        .orElse(false));
        // Only charities that have registered with us can receive donations; null shows the "not registered" box
        model.addAttribute("registeredCharity", charityRepository.findByCharityNumber(registeredNumber)
                .map(c -> new RegisteredCharity(c.getId(), c.getName()))
                .orElse(null));
        return "charities/show";
    }

    // The logo in the charity's circle (fragments/charity-avatar.html), found on its website. Asking also starts a
    // background lookup if one is due. A ResponseEntity rather than ResponseStatusException, so the 404 carries its
    // cache header
    @GetMapping("/charities/{registeredNumber:\\d+}/logo")
    public ResponseEntity<byte[]> charityLogo(@PathVariable long registeredNumber) {
        Optional<CharityLogo> stored = charityLogoService.logoFor(registeredNumber);
        if (stored.isPresent() && stored.get().getStatus() == CharityLogo.Status.FOUND) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(1)))
                    .contentType(MediaType.parseMediaType(stored.get().getContentType()))
                    .body(stored.get().getImage());
        }
        // A stored NONE or FAILED is cached for an hour, so a page full of charities without logos doesn't keep
        // asking. Nothing stored yet (a lookup queued, running or skipped): not cached, so the next visit gets it
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(stored.isPresent() ? CacheControl.maxAge(Duration.ofHours(1)) : CacheControl.noStore())
                .build();
    }

    @ExceptionHandler(CharityCommissionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String charityDataUnavailable() {
        return "charities/unavailable";
    }
}
