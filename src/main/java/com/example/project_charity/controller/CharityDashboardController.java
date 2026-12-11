package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.SavedCharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.service.DonationTimeline;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

// The logged-in charity's own dashboard: total raised, donors, how often it's been saved, charts over time
// (DonationTimeline, drawn by static/js/dashboard-chart.js) and every donation
@Controller
public class CharityDashboardController {

    private final CharityRepository charityRepository;
    private final TransactionRepository transactionRepository;
    private final SavedCharityRepository savedCharityRepository;
    private final Clock clock;

    public CharityDashboardController(CharityRepository charityRepository, TransactionRepository transactionRepository,
                                      SavedCharityRepository savedCharityRepository, Clock clock) {
        this.charityRepository = charityRepository;
        this.transactionRepository = transactionRepository;
        this.savedCharityRepository = savedCharityRepository;
        this.clock = clock;
    }

    // One row of the donations table
    public record DashboardDonation(String username, int amountPence, Instant createdAt) {
        static DashboardDonation from(Transaction t) {
            return new DashboardDonation(t.getUser() == null ? null : t.getUser().getUsername(),
                    t.getAmountPence() == null ? 0 : t.getAmountPence(), t.getCreatedAt());
        }
    }

    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal OidcUser principal, Model model) {
        Charity me = charityRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found"));
        List<Transaction> donations = transactionRepository.findByCharityIdOrderByCreatedAtDesc(me.getId());

        model.addAttribute("charity", me);
        model.addAttribute("raisedPence", me.getRaisedPence() == null ? 0 : me.getRaisedPence());
        model.addAttribute("donationCount", donations.size());
        model.addAttribute("donorCount", donations.stream()
                .filter(t -> t.getUser() != null).map(t -> t.getUser().getId()).distinct().count());
        model.addAttribute("savedCount", savedCharityRepository.countByCharityId(me.getId()));
        model.addAttribute("timeline", DonationTimeline.of(donations, clock.instant()));
        model.addAttribute("donations", donations.stream().map(DashboardDonation::from).toList());
        return "dashboard/index";
    }
}
