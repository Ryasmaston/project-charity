package com.example.project_charity.controller;

import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduledDonation;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.InsufficientFundsException;
import com.example.project_charity.service.Money;
import com.example.project_charity.service.InvalidScheduleException;
import com.example.project_charity.service.ScheduleNotFoundException;
import com.example.project_charity.service.ScheduleTargetOption;
import com.example.project_charity.service.ScheduledDonationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

// The buttons in the profile page's "Scheduled donations" section. Each one redirects back to that section,
// with a message shown there (scheduleMessage / scheduleError). /profile/** is for user accounts only (SecurityConfig).
@Controller
@RequestMapping("/profile/schedules")
@RequiredArgsConstructor
public class ScheduledDonationsController {

    static final String BACK = "redirect:/profile#schedules";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK);

    private final ScheduledDonationService scheduledDonationService;
    private final UserRepository userRepository;

    // target is e.g. "pie:5" or "charity:3"; amount is in pounds (e.g. "12.50"); startOn is the first payment date, as the date picker sends it
    // (e.g. "2026-12-14"). On an error the form opens again with the same target picked.
    @PostMapping
    public String create(@AuthenticationPrincipal OidcUser principal,
                         @RequestParam(required = false) String target,
                         @RequestParam(required = false) BigDecimal amount,
                         @RequestParam(required = false) String frequency,
                         @RequestParam(required = false) String startOn,
                         RedirectAttributes redirect) {
        User me = currentUser(principal);
        var parsedTarget = ScheduleTargetOption.parse(target);
        try {
            if (parsedTarget.isEmpty()) {
                throw new InvalidScheduleException("Choose a charity or one of your pies");
            }
            ScheduledDonation created = scheduledDonationService.create(me.getId(), parsedTarget.get().type(),
                    parsedTarget.get().id(), Money.toPence(amount), parseFrequency(frequency), parseDate(startOn));
            redirect.addFlashAttribute("scheduleMessage", "Scheduled. The first payment is on "
                    + date(created.getNextRunOn()) + ".");
            return BACK;
        } catch (InvalidScheduleException e) {
            redirect.addFlashAttribute("scheduleError", e.getMessage());
            if (parsedTarget.isEmpty()) {
                return BACK;
            }
            return "redirect:" + UriComponentsBuilder.fromPath("/profile")
                    .queryParam("schedule", ScheduleTargetOption.value(parsedTarget.get().type(), parsedTarget.get().id()))
                    .fragment("schedules").build().toUriString();
        }
    }

    @PostMapping("/{id}/pay-now")
    public String payNow(@AuthenticationPrincipal OidcUser principal, @PathVariable Long id, RedirectAttributes redirect) {
        Long userId = currentUser(principal).getId();
        return act(redirect, () -> {
            LocalDate next = scheduledDonationService.payNow(userId, id);
            return "Donated. The next payment is on " + date(next) + ".";
        });
    }

    @PostMapping("/{id}/pause")
    public String pause(@AuthenticationPrincipal OidcUser principal, @PathVariable Long id, RedirectAttributes redirect) {
        Long userId = currentUser(principal).getId();
        return act(redirect, () -> {
            scheduledDonationService.pause(userId, id);
            return "Schedule paused. Nothing will be paid until you resume it.";
        });
    }

    @PostMapping("/{id}/resume")
    public String resume(@AuthenticationPrincipal OidcUser principal, @PathVariable Long id, RedirectAttributes redirect) {
        Long userId = currentUser(principal).getId();
        return act(redirect, () -> {
            LocalDate next = scheduledDonationService.resume(userId, id);
            return "Schedule resumed. The next payment is on " + date(next) + ".";
        });
    }

    @PostMapping("/{id}/delete")
    public String delete(@AuthenticationPrincipal OidcUser principal, @PathVariable Long id, RedirectAttributes redirect) {
        Long userId = currentUser(principal).getId();
        return act(redirect, () -> {
            scheduledDonationService.delete(userId, id);
            return "Schedule deleted. Past donations stay in your history.";
        });
    }

    private interface Action {
        String run();
    }

    // Runs an action and turns the result, or the reason it couldn't happen, into the section's message
    private static String act(RedirectAttributes redirect, Action action) {
        try {
            redirect.addFlashAttribute("scheduleMessage", action.run());
        } catch (InvalidScheduleException e) {
            redirect.addFlashAttribute("scheduleError", e.getMessage());
        } catch (InsufficientFundsException e) {
            redirect.addFlashAttribute("scheduleError", "You don't have enough funds for this payment. Top up first.");
        } catch (ScheduleNotFoundException e) {
            redirect.addFlashAttribute("scheduleError", "That schedule no longer exists.");
        }
        return BACK;
    }

    private static ScheduleFrequency parseFrequency(String frequency) {
        try {
            return frequency == null ? null : ScheduleFrequency.valueOf(frequency);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // Null for a missing or malformed date; the service then says what's wanted
    private static LocalDate parseDate(String date) {
        try {
            return date == null || date.isBlank() ? null : LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String date(LocalDate date) {
        return DATE.format(date);
    }

    private User currentUser(OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
