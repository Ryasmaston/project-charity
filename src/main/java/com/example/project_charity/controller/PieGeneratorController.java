package com.example.project_charity.controller;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.InvalidPieException;
import com.example.project_charity.service.PieGeneratorService;
import com.example.project_charity.service.PieGeneratorService.PieDraft;
import com.example.project_charity.service.PieGeneratorUnavailableException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

// Experimental: a suggested pie from a paragraph. Returns a draft for the pie editor; nothing is saved.
@RestController
@RequestMapping("/api/users/me/pies/generate")
public class PieGeneratorController {

    // Each call spends Voyage tokens, so a user gets this many an hour (from their first)
    static final int HOURLY_LIMIT = 20;

    public record GenerateRequest(@NotBlank @Size(max = PieGeneratorService.MAX_LENGTH) String description) {}

    private final PieGeneratorService pieGeneratorService;
    private final UserRepository userRepository;
    private final Cache<Long, AtomicInteger> recentCalls = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1))
            .maximumSize(10_000)
            .build();

    public PieGeneratorController(PieGeneratorService pieGeneratorService, UserRepository userRepository) {
        this.pieGeneratorService = pieGeneratorService;
        this.userRepository = userRepository;
    }

    @PostMapping
    public PieDraft generate(@AuthenticationPrincipal OidcUser principal, @Valid @RequestBody GenerateRequest request) {
        if (!pieGeneratorService.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        User me = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (recentCalls.get(me.getId(), id -> new AtomicInteger()).incrementAndGet() > HOURLY_LIMIT) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "You've generated a lot of pies this hour. Try again later.");
        }
        return pieGeneratorService.generate(request.description());
    }

    // So the page's toast gets a message for these too (Spring's default error body leaves it out)
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("message", e.getReason() == null ? "" : e.getReason()));
    }

    @ExceptionHandler(InvalidPieException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(InvalidPieException e) {
        return Map.of("message", e.getMessage());
    }

    @ExceptionHandler(PieGeneratorUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> unavailable(PieGeneratorUnavailableException e) {
        return Map.of("message", e.getMessage());
    }
}
