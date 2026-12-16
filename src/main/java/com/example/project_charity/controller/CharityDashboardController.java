package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.SavedCharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.service.DonationTimeline;
import com.example.project_charity.service.Money;
import com.example.project_charity.service.SocialLinks;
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

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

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

    // One row of the donations table. An anonymous donation never carries the donor's name
    public record DashboardDonation(String username, int amountPence, Instant createdAt, String message,
                                    boolean anonymous, boolean giftAid) {
        static DashboardDonation from(Transaction t) {
            String username = t.isAnonymous() || t.getUser() == null ? null : t.getUser().getUsername();
            return new DashboardDonation(username, t.getAmountPence() == null ? 0 : t.getAmountPence(),
                    t.getCreatedAt(), t.getMessage(), t.isAnonymous(), t.isGiftAid());
        }
    }

    static final String SOCIAL_SAVED = "Social media updated.";
    static final String INVALID_FACEBOOK_URL = "That isn't a Facebook page link. Use one like https://www.facebook.com/yourcharity.";
    static final String INVALID_CURATOR_FEED_ID = "That isn't a Curator.io feed ID. It's the letters, numbers and dashes in your feed's embed code.";

    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal OidcUser principal, Model model) {
        Charity me = currentCharity(principal);
        List<Transaction> donations = transactionRepository.findByCharityIdOrderByCreatedAtDesc(me.getId());

        model.addAttribute("charity", me);
        model.addAttribute("raisedPence", me.getRaisedPence() == null ? 0 : me.getRaisedPence());
        model.addAttribute("donationCount", donations.size());
        model.addAttribute("donorCount", donations.stream()
                .filter(t -> t.getUser() != null).map(t -> t.getUser().getId()).distinct().count());
        model.addAttribute("savedCount", savedCharityRepository.countByCharityId(me.getId()));
        long giftAidEligible = donations.stream()
                .filter(t -> t.isGiftAid() && t.getAmountPence() != null).mapToLong(Transaction::getAmountPence).sum();
        model.addAttribute("giftAidEligiblePence", giftAidEligible);
        model.addAttribute("giftAidPence", Money.giftAid(giftAidEligible));
        model.addAttribute("timeline", DonationTimeline.of(donations, clock.instant()));
        model.addAttribute("donations", donations.stream().map(DashboardDonation::from).toList());
        return "dashboard/index";
    }

    // The "Social media" form: what the charity page's "Latest posts" shows. Blank fields clear the setting;
    // with no Facebook link, the charity page uses the one on the charity's website.
    @PostMapping("/dashboard/social")
    public String updateSocial(@AuthenticationPrincipal OidcUser principal,
                               @RequestParam(required = false) String facebookUrl,
                               @RequestParam(defaultValue = "false") boolean showFacebook,
                               @RequestParam(required = false) String curatorFeedId,
                               RedirectAttributes redirect) {
        Charity me = currentCharity(principal);

        String facebook = blankToNull(facebookUrl);
        Optional<String> normalised = SocialLinks.normaliseFacebookUrl(facebook);
        if (facebook != null && normalised.isEmpty()) {
            return backWithError(redirect, INVALID_FACEBOOK_URL);
        }
        String curator = blankToNull(curatorFeedId);
        if (curator != null && !SocialLinks.isValidCuratorFeedId(curator)) {
            return backWithError(redirect, INVALID_CURATOR_FEED_ID);
        }

        me.setFacebookUrl(normalised.orElse(null));
        me.setShowFacebook(showFacebook);
        me.setCuratorFeedId(curator);
        charityRepository.save(me);
        redirect.addFlashAttribute("socialMessage", SOCIAL_SAVED);
        return "redirect:/dashboard#social";
    }

    private Charity currentCharity(OidcUser principal) {
        return charityRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found"));
    }

    private static String backWithError(RedirectAttributes redirect, String error) {
        redirect.addFlashAttribute("socialError", error);
        return "redirect:/dashboard#social";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
