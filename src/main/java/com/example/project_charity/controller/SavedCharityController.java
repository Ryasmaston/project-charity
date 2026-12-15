package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CharityNotFoundException;
import com.example.project_charity.service.SavedCharityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

// The logged-in user's saved charities: the Save button on a charity's page, and the home page's list
@RestController
@RequestMapping("/api/users/me/saved-charities")
@RequiredArgsConstructor
public class SavedCharityController {

    private final SavedCharityService savedCharityService;
    private final UserRepository userRepository;

    // A record, not the entity, so the charity's auth0Id doesn't leak
    public record SavedCharityResponse(Long id, String name, String initials, Long charityNumber, int raisedPence) {
        static SavedCharityResponse from(Charity c) {
            return new SavedCharityResponse(c.getId(), c.getName(), c.getInitials(), c.getCharityNumber(),
                    c.getRaisedPence() == null ? 0 : c.getRaisedPence());
        }
    }

    @GetMapping
    public List<SavedCharityResponse> getSaved(@AuthenticationPrincipal OidcUser principal) {
        return savedCharityService.savedCharities(me(principal).getId()).stream()
                .map(SavedCharityResponse::from).toList();
    }

    @PutMapping("/{charityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal OidcUser principal, @PathVariable Long charityId) {
        savedCharityService.save(me(principal).getId(), charityId);
    }

    @DeleteMapping("/{charityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsave(@AuthenticationPrincipal OidcUser principal, @PathVariable Long charityId) {
        savedCharityService.unsave(me(principal).getId(), charityId);
    }

    @ExceptionHandler(CharityNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> notFound(CharityNotFoundException e) {
        return Map.of("message", e.getMessage());
    }

    private User me(OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
