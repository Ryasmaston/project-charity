package com.example.project_charity.controller;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.GivingService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

// "Your giving": the logged-in user's portfolio of donations (GivingService), the user's side of the charity Dashboard
@Controller
public class GivingPageController {

    private final UserRepository userRepository;
    private final GivingService givingService;

    public GivingPageController(UserRepository userRepository, GivingService givingService) {
        this.userRepository = userRepository;
        this.givingService = givingService;
    }

    @GetMapping("/giving")
    public String giving(@AuthenticationPrincipal OidcUser principal, Model model) {
        User me = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        model.addAttribute("portfolio", givingService.portfolioFor(me.getId()));
        model.addAttribute("recentDonations", givingService.recentDonationsFor(me.getId()));
        model.addAttribute("giftAidPence", givingService.giftAidPenceFor(me.getId()));
        model.addAttribute("giftAidDeclared", me.getGiftAidDeclaredAt() != null);
        // For the share card, which can name the user (giving/index.html, #share-card)
        model.addAttribute("shareName", me.getUsername());
        return "giving/index";
    }
}
