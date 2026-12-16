package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.DonationTimeline;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

// Account settings for user and charity accounts: the email and password they log in with.
// Logins live in Auth0, so changes go through its Management API. Only database logins ("auth0|...") can change them:
// social logins (e.g. "google-oauth2|...") are managed by their provider. User accounts also keep a copy of the email
// in users.email, kept in step here; charities have no local copy.
@Controller
public class AccountPageController {

    private static final Logger log = LoggerFactory.getLogger(AccountPageController.class);

    static final int MIN_PASSWORD = 8;
    static final int MAX_EMAIL = 100;
    static final int MAX_USERNAME = 50;

    private final Auth0ManagementClient auth0Client;
    private static final DateTimeFormatter DECLARED_ON = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);

    private final UserRepository userRepository;
    private final Clock clock;

    public AccountPageController(Auth0ManagementClient auth0Client, UserRepository userRepository, Clock clock) {
        this.auth0Client = auth0Client;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @GetMapping("/account")
    public String account(@AuthenticationPrincipal OidcUser principal, Model model) {
        model.addAttribute("email", currentEmail(principal));
        model.addAttribute("canChangeLogin", canChangeLogin(principal));
        // Only user accounts have a username (charities go by their registered name)
        userRepository.findByAuth0Id(principal.getSubject()).ifPresent(u -> {
            model.addAttribute("username", u.getUsername());
            model.addAttribute("giftAidDeclaredOn", u.getGiftAidDeclaredAt() == null ? null
                    : DECLARED_ON.format(u.getGiftAidDeclaredAt().atZone(DonationTimeline.ZONE)));
        });
        return "account/index";
    }

    // Gift Aid declaration: user accounts only. Donations made while it's on are marked for Gift Aid
    // (TransactionService.donate); turning it off doesn't change donations already made.
    @PostMapping("/account/gift-aid")
    public String giftAid(@AuthenticationPrincipal OidcUser principal,
                          @RequestParam(defaultValue = "false") boolean declared, RedirectAttributes redirect) {
        User user = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Only user accounts can declare Gift Aid"));
        if (!declared) {
            user.setGiftAidDeclaredAt(null);
        } else if (user.getGiftAidDeclaredAt() == null) {
            user.setGiftAidDeclaredAt(clock.instant());
        }
        userRepository.save(user);
        redirect.addFlashAttribute("message", declared ? "Gift Aid declaration saved" : "Gift Aid declaration withdrawn");
        return "redirect:/account";
    }

    // The username is ours alone (users.username), so unlike email and password it isn't sent to Auth0
    @PostMapping("/account/username")
    public String changeUsername(@AuthenticationPrincipal OidcUser principal, @RequestParam String username,
                                 RedirectAttributes redirect) {
        User user = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Only user accounts have a username"));
        String newUsername = username.trim();
        if (newUsername.isEmpty() || newUsername.length() > MAX_USERNAME) {
            return error(redirect, "Your username needs 1 to " + MAX_USERNAME + " characters.");
        }
        if (newUsername.equals(user.getUsername())) {
            return "redirect:/account";
        }
        if (userRepository.existsByUsername(newUsername)) {
            return error(redirect, "That username is taken.");
        }
        user.setUsername(newUsername);
        userRepository.save(user);
        redirect.addFlashAttribute("message", "Username updated");
        return "redirect:/account";
    }

    @PostMapping("/account/email")
    public String changeEmail(@AuthenticationPrincipal OidcUser principal, @RequestParam String email,
                              RedirectAttributes redirect) {
        requireDatabaseLogin(principal);
        String newEmail = email.trim();
        if (newEmail.isEmpty() || !newEmail.contains("@") || newEmail.length() > MAX_EMAIL) {
            return error(redirect, "Enter a valid email address.");
        }
        Optional<User> user = userRepository.findByAuth0Id(principal.getSubject());
        if (user.isPresent()) {
            if (newEmail.equalsIgnoreCase(user.get().getEmail())) {
                return "redirect:/account";
            }
            if (userRepository.existsByEmail(newEmail)) {
                return error(redirect, "That email is already registered.");
            }
        }
        try {
            auth0Client.updateEmail(principal.getSubject(), newEmail);
        } catch (RestClientException e) {
            logAuth0Failure("email", e);
            return error(redirect, "We couldn't change your email. It may already be in use. Please try again.");
        }
        user.ifPresent(u -> {
            u.setEmail(newEmail);
            userRepository.save(u);
        });
        redirect.addFlashAttribute("message", "Email updated. Check your inbox to verify it.");
        return "redirect:/account";
    }

    @PostMapping("/account/password")
    public String changePassword(@AuthenticationPrincipal OidcUser principal, @RequestParam String password,
                                 @RequestParam String confirmPassword, RedirectAttributes redirect) {
        requireDatabaseLogin(principal);
        if (!password.equals(confirmPassword)) {
            return error(redirect, "The passwords don't match.");
        }
        if (password.length() < MIN_PASSWORD) {
            return error(redirect, "Your password needs at least " + MIN_PASSWORD + " characters.");
        }
        try {
            auth0Client.updatePassword(principal.getSubject(), password);
        } catch (RestClientException e) {
            logAuth0Failure("password", e);
            return error(redirect, "That password wasn't accepted. Try a stronger one, with a mix of letters, numbers and symbols.");
        }
        redirect.addFlashAttribute("message", "Password updated");
        return "redirect:/account";
    }

    private String currentEmail(OidcUser principal) {
        try {
            String email = auth0Client.getEmail(principal.getSubject());
            if (email != null) {
                return email;
            }
        } catch (RestClientException e) {
            // Fall back to the email from login
        }
        return principal.getEmail();
    }

    // Auth0's reply says why it refused (e.g. a missing update:users scope or an unknown connection).
    // Its error bodies describe the problem and never echo the password back.
    private static void logAuth0Failure(String change, RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            log.warn("Auth0 refused a {} change: {} {}", change, response.getStatusCode(), response.getResponseBodyAsString());
        } else {
            log.warn("Auth0 {} change failed: {}", change, e.getMessage());
        }
    }

    private static boolean canChangeLogin(OidcUser principal) {
        return principal.getSubject().startsWith("auth0|");
    }

    private static void requireDatabaseLogin(OidcUser principal) {
        if (!canChangeLogin(principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Social logins are changed with their provider");
        }
    }

    private static String error(RedirectAttributes redirect, String message) {
        redirect.addFlashAttribute("error", message);
        return "redirect:/account";
    }
}
