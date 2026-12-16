package com.example.project_charity.controller;

import com.example.project_charity.controller.PublicPieController.PublicPieResponse;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PublicPieSort;
import com.example.project_charity.service.UserPreferences;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

// The /pies pages: pies people have shared, and a page per shared pie (its share link).
// Tabs are server-rendered like /markets: Curated (Project Charity's own pies), Popular and New.
@Controller
@RequiredArgsConstructor
public class PiesPageController {

    static final int PAGE_LIMIT = 24;

    static final String CURATED = "curated";

    private final PieService pieService;
    private final UserRepository userRepository;
    private final CategoryPreferenceService categoryPreferenceService;

    // Experimental: shows "Describe a pie" in Your pies (PieGeneratorController)
    @Value("${pie-generator.enabled:false}")
    private boolean pieGeneratorEnabled;

    // Curated (Project Charity's own pies) is the default. Popular and New are pies users shared.
    // An unknown ?view= (e.g. edited in the address bar) shows Curated rather than an error page.
    @GetMapping("/pies")
    public String pies(@AuthenticationPrincipal OidcUser principal,
                       @RequestParam(required = false) String view, Model model) {
        Optional<PublicPieSort> sort = PublicPieSort.parse(view);
        Long myId = myUserId(principal);
        UserPreferences myPreferences = myId == null ? null : categoryPreferenceService.preferencesFor(myId);

        List<Pie> pies = sort.map(s -> pieService.publicPies(s, PAGE_LIMIT)).orElseGet(pieService::curatedPies);
        Map<Long, Long> copies = pieService.copyCounts(pies.stream().map(Pie::getId).toList());
        List<PublicPieResponse> shown = pies.stream()
                .map(pie -> PublicPieController.response(pie, copies.getOrDefault(pie.getId(), 0L), myId, myPreferences))
                .toList();
        if (sort.isEmpty()) {
            // Pies for the user's causes, or the people they want to help, first; each part keeps the list's order
            shown = Stream.concat(shown.stream().filter(PublicPieResponse::forYou),
                    shown.stream().filter(p -> !p.forYou())).toList();
        }

        model.addAttribute("view", sort.map(PublicPieSort::param).orElse(CURATED));
        model.addAttribute("pies", shown);
        model.addAttribute("canCopy", canCopy(principal));
        model.addAttribute("pieGenerator", pieGeneratorEnabled);
        return "pies/index";
    }

    // A private or deleted pie shows a friendly "not available" page, so an old share link doesn't look broken
    @GetMapping("/pies/{pieId}")
    public String pie(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId,
                      Model model, HttpServletResponse response) {
        Pie pie;
        try {
            pie = pieService.getPublicPie(pieId);
        } catch (PieNotFoundException e) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return "pies/not-found";
        }
        long copies = pieService.copyCounts(Set.of(pieId)).getOrDefault(pieId, 0L);
        PublicPieResponse shown = PublicPieController.response(pie, copies, myUserId(principal));
        model.addAttribute("pie", shown);
        model.addAttribute("canCopy", canCopy(principal));
        return "pies/show";
    }

    // Only user accounts can copy (charity and pending accounts have no pies)
    private static boolean canCopy(OidcUser principal) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> AccountRoleResolver.ROLE_USER.equals(a.getAuthority()));
    }

    private Long myUserId(OidcUser principal) {
        if (principal == null) {
            return null;
        }
        return userRepository.findByAuth0Id(principal.getSubject()).map(User::getId).orElse(null);
    }
}
