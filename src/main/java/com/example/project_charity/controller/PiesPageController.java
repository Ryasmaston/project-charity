package com.example.project_charity.controller;

import com.example.project_charity.controller.PublicPieController.PublicPieResponse;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PublicPieSort;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;
import java.util.Set;

// The /pies pages: pies people have shared, and a page per shared pie (its share link).
// Tabs are server-rendered like /markets; later tabs (e.g. curated or suggested pies) slot in the same way.
@Controller
@RequiredArgsConstructor
public class PiesPageController {

    static final int PAGE_LIMIT = 24;

    private final PieService pieService;
    private final UserRepository userRepository;

    // An unknown ?view= (e.g. edited in the address bar) shows Popular rather than an error page
    @GetMapping("/pies")
    public String pies(@AuthenticationPrincipal OidcUser principal,
                       @RequestParam(required = false) String view, Model model) {
        PublicPieSort sort = PublicPieSort.parse(view).orElse(PublicPieSort.POPULAR);
        List<Pie> pies = pieService.publicPies(sort, PAGE_LIMIT);
        Map<Long, Long> copies = pieService.copyCounts(pies.stream().map(Pie::getId).toList());
        Long myId = myUserId(principal);

        model.addAttribute("view", sort.param());
        model.addAttribute("pies", pies.stream()
                .map(pie -> PublicPieController.response(pie, copies.getOrDefault(pie.getId(), 0L), myId))
                .toList());
        model.addAttribute("canCopy", canCopy(principal));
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
