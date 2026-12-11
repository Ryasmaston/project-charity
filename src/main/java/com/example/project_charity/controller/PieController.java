package com.example.project_charity.controller;

import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CharityNotFoundException;
import com.example.project_charity.service.DuplicatePieNameException;
import com.example.project_charity.service.InsufficientFundsException;
import com.example.project_charity.service.InvalidPieException;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PieSliceRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The logged-in user's pies: saved splits of money across several charities
@RestController
@RequestMapping("/api/users/me/pies")
@RequiredArgsConstructor
public class PieController {

    private final PieService pieService;
    private final UserRepository userRepository;

    public record SliceRequest(@NotNull @Positive Long charityId,
                               @NotNull @Positive @Max(100) Integer percentage) {}

    // visibility: PRIVATE or PUBLIC. Left out, a new pie is private and an edited pie keeps its visibility.
    // copiedFromPieId: only read when creating, for a copy of someone else's public pie.
    public record PieRequest(@NotBlank @Size(max = 50) String name,
                             @NotEmpty List<@Valid SliceRequest> slices,
                             PieVisibility visibility,
                             @Positive Long copiedFromPieId) {}

    public record PieDonationRequest(@NotNull @Positive @Max(10_000) Integer amountPence) {}

    // Responses are records, not entities: Pie -> slices -> pie would loop, and User holds the auth0Id
    public record SliceResponse(Long charityId, String charityName, int percentage) {}

    public record PieResponse(Long id, String name, Instant createdAt, PieVisibility visibility,
                              Long copiedFromPieId, long copyCount, List<SliceResponse> slices) {
        static PieResponse from(Pie pie, long copyCount) {
            return new PieResponse(pie.getId(), pie.getName(), pie.getCreatedAt(), pie.getVisibility(),
                    pie.getCopiedFromPieId(), copyCount,
                    pie.getSlices().stream().map(PieController::sliceResponse).toList());
        }
    }

    public record DonationPart(Long charityId, String charityName, int amountPence) {}

    public record PieDonationResponse(Long pieId, int amountPence, int balancePenceRemaining, List<DonationPart> donations) {}

    @GetMapping
    public List<PieResponse> getMyPies(@AuthenticationPrincipal OidcUser principal) {
        List<Pie> pies = pieService.piesFor(me(principal).getId());
        Map<Long, Long> copies = pieService.copyCounts(pies.stream().map(Pie::getId).toList());
        return pies.stream().map(pie -> PieResponse.from(pie, copies.getOrDefault(pie.getId(), 0L))).toList();
    }

    @GetMapping("/{pieId}")
    public PieResponse getPie(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId) {
        return withCopyCount(pieService.getPie(me(principal).getId(), pieId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PieResponse createPie(@AuthenticationPrincipal OidcUser principal, @Valid @RequestBody PieRequest request) {
        return withCopyCount(pieService.createPie(me(principal).getId(), request.name(), toSlices(request),
                request.visibility(), request.copiedFromPieId()));
    }

    @PutMapping("/{pieId}")
    public PieResponse updatePie(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId,
                                 @Valid @RequestBody PieRequest request) {
        return withCopyCount(pieService.updatePie(me(principal).getId(), pieId, request.name(), toSlices(request),
                request.visibility()));
    }

    @DeleteMapping("/{pieId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePie(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId) {
        pieService.deletePie(me(principal).getId(), pieId);
    }

    // DONATE: split an amount across the pie's charities
    @PostMapping("/{pieId}/donations")
    @ResponseStatus(HttpStatus.CREATED)
    public PieDonationResponse donate(@AuthenticationPrincipal OidcUser principal, @PathVariable Long pieId,
                                      @Valid @RequestBody PieDonationRequest request) {
        User me = me(principal);
        List<Transaction> donations = pieService.donateViaPie(me.getId(), pieId, request.amountPence());
        List<DonationPart> parts = donations.stream()
                .map(t -> new DonationPart(t.getCharity().getId(), t.getCharity().getName(), t.getAmountPence()))
                .toList();
        int remaining = donations.getLast().getUser().getBalancePence();
        return new PieDonationResponse(pieId, request.amountPence(), remaining, parts);
    }

    // The service's exceptions, as HTTP statuses. Same codes as the single-donation route.
    @ExceptionHandler({PieNotFoundException.class, CharityNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(IllegalArgumentException e) {
        return Map.of("message", e.getMessage());
    }

    @ExceptionHandler({DuplicatePieNameException.class, InsufficientFundsException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> conflict(IllegalArgumentException e) {
        return Map.of("message", e.getMessage());
    }

    @ExceptionHandler(InvalidPieException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(InvalidPieException e) {
        return Map.of("message", e.getMessage());
    }

    private User me(OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private PieResponse withCopyCount(Pie pie) {
        return PieResponse.from(pie, pieService.copyCounts(Set.of(pie.getId())).getOrDefault(pie.getId(), 0L));
    }

    private static List<PieSliceRequest> toSlices(PieRequest request) {
        return request.slices().stream()
                .map(s -> new PieSliceRequest(s.charityId(), s.percentage()))
                .toList();
    }

    static SliceResponse sliceResponse(PieSlice slice) {
        return new SliceResponse(slice.getCharity().getId(), slice.getCharity().getName(), slice.getPercentage());
    }
}
