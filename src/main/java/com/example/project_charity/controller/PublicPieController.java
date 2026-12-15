package com.example.project_charity.controller;

import com.example.project_charity.controller.PieController.SliceResponse;
import com.example.project_charity.model.Pie;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PublicPieSort;
import com.example.project_charity.service.UserPreferences;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Pies their owners have shared, for any logged-in account to see. Copying one is a normal
// create on /api/users/me/pies with copiedFromPieId, so only user accounts can copy.
@RestController
@RequestMapping("/api/pies")
@RequiredArgsConstructor
public class PublicPieController {

    static final int MAX_LIMIT = 50;

    private final PieService pieService;
    private final UserRepository userRepository;

    // Only the owner's username is shown, never their email or Auth0 id.
    // ownerName can be null, for pies the site itself provides in future (shown as "Project Charity").
    // mine: whether the logged-in user owns it, so the page can hide "Copy".
    // Curated pies (no owner) also have a description and cause: a short name, e.g. "Animals", or who the pie
    // helps, e.g. "Children". forYou says it's one the user chose. All three are null/false for users' pies.
    public record PublicPieResponse(Long id, String name, String ownerName, boolean mine, Instant sharedAt,
                                    long copyCount, List<SliceResponse> slices,
                                    String description, String cause, boolean forYou) {}

    @GetMapping("/public")
    public List<PublicPieResponse> getPublicPies(@AuthenticationPrincipal OidcUser principal,
                                                 @RequestParam(defaultValue = "popular") String sort,
                                                 @RequestParam(defaultValue = "20") int limit) {
        PublicPieSort order = PublicPieSort.parse(sort)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown sort: use popular or new"));
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIMIT);
        }
        List<Pie> pies = pieService.publicPies(order, limit);
        Map<Long, Long> copies = pieService.copyCounts(pies.stream().map(Pie::getId).toList());
        Long myId = myUserId(principal);
        return pies.stream().map(pie -> response(pie, copies.getOrDefault(pie.getId(), 0L), myId)).toList();
    }

    @GetMapping("/{pieId}")
    public PublicPieResponse getPublicPie(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId) {
        Pie pie = pieService.getPublicPie(pieId);
        long copies = pieService.copyCounts(Set.of(pieId)).getOrDefault(pieId, 0L);
        return response(pie, copies, myUserId(principal));
    }

    @ExceptionHandler(PieNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(PieNotFoundException e) {
        return Map.of("message", "Pie not found");
    }

    static PublicPieResponse response(Pie pie, long copies, Long myUserId) {
        return response(pie, copies, myUserId, null);
    }

    // myPreferences: the logged-in user's causes and who they want to help, to flag curated pies for them (or null)
    static PublicPieResponse response(Pie pie, long copies, Long myUserId, UserPreferences myPreferences) {
        Long ownerId = pie.getUser() == null ? null : pie.getUser().getId();
        return new PublicPieResponse(pie.getId(), pie.getName(),
                pie.getUser() == null ? null : pie.getUser().getUsername(),
                ownerId != null && ownerId.equals(myUserId),
                pie.getSharedAt(), copies,
                pie.getSlices().stream().map(PieController::sliceResponse).toList(),
                pie.getDescription(), cause(pie), isForYou(pie, myPreferences));
    }

    private static String cause(Pie pie) {
        if (pie.getCategory() != null) {
            return pie.getCategory().getShortName();
        }
        return pie.getBeneficiary() == null ? null : pie.getBeneficiary().getShortName();
    }

    static boolean isForYou(Pie pie, UserPreferences preferences) {
        return preferences != null
                && ((pie.getCategory() != null && preferences.what().contains(pie.getCategory()))
                    || (pie.getBeneficiary() != null && preferences.who().contains(pie.getBeneficiary())));
    }

    // Null for charity and pending accounts, which have no user record
    private Long myUserId(OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject()).map(u -> u.getId()).orElse(null);
    }
}
