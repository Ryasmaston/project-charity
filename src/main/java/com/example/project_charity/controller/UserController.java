package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.model.CharityInitials;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CharityNotFoundException;
import com.example.project_charity.service.InsufficientFundsException;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final Auth0ManagementClient auth0Client;
    private final UserService userService;
    private final TransactionService transactionService;

    public UserController(UserRepository userRepository, Auth0ManagementClient auth0Client,
                          UserService userService, TransactionService transactionService) {
        this.userRepository = userRepository;
        this.auth0Client = auth0Client;
        this.userService = userService;
        this.transactionService = transactionService;
    }

    public record UpdateUserRequest(
            @Size(max = 50) String username,
            @Email @Size(max = 100) String email,
            String password) {}

    public record TopUpRequest(@NotNull @Positive @Max(10_000) Integer amountPence) {}

    public record DonateRequest(
            @NotNull @Positive Long charityId,
            @NotNull @Positive @Max(10_000) Integer amountPence,
            @Size(max = TransactionService.MAX_MESSAGE_LENGTH) String message,
            Boolean anonymous) {
        public DonateRequest(Long charityId, Integer amountPence) {
            this(charityId, amountPence, null, null);
        }
    }

    // What a donation returns: no nested User/Charity, so no auth0Ids leak
    public record DonationResponse(Long transactionId, Long charityId, String charityName,
                                   int amountPence, int balancePenceRemaining, Instant createdAt, String message,
                                   boolean anonymous) {
        static DonationResponse from(Transaction t) {
            return new DonationResponse(t.getId(), t.getCharity().getId(), t.getCharity().getName(),
                    t.getAmountPence(), t.getUser().getBalancePence(), t.getCreatedAt(), t.getMessage(),
                    t.isAnonymous());
        }
    }

    // One line of donation history: no nested User/Charity, so no auth0Ids leak
    public record DonationSummary(Long transactionId, Long charityId, String charityName,
                                  int amountPence, Instant createdAt, String message, boolean anonymous) {
        static DonationSummary from(Transaction t) {
            return new DonationSummary(t.getId(), t.getCharity().getId(), t.getCharity().getName(),
                    t.getAmountPence(), t.getCreatedAt(), t.getMessage(), t.isAnonymous());
        }

        // For its avatar on the profile page (not a getter, so it stays out of the JSON)
        public String initials() {
            return CharityInitials.of(charityName);
        }
    }

    // READ (all)
    @GetMapping
    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    // READ (one)
    @GetMapping("/{id}")
    public User getUser(@PathVariable Long id) {
        return findOr404(id);
    }

    // READ (logged-in user)
    @GetMapping("/me")
    public User getMe(@AuthenticationPrincipal OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    // TOP UP (adds pence to the balance): always the logged-in user's own account
    @PostMapping("/me/top-up")
    public User topUp(@AuthenticationPrincipal OidcUser principal,
                      @Valid @RequestBody TopUpRequest request) {
        User me = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return userService.topUp(me.getId(), request.amountPence());
    }

    // READ the logged-in user's donations, newest first
    @GetMapping("/me/donations")
    public List<DonationSummary> getMyDonations(@AuthenticationPrincipal OidcUser principal) {
        User me = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return transactionService.donationsBy(me.getId()).stream().map(DonationSummary::from).toList();
    }

    // DONATE: the logged-in user gives some of their balance to a charity
    @PostMapping("/me/donations")
    @ResponseStatus(HttpStatus.CREATED)
    public DonationResponse donate(@AuthenticationPrincipal OidcUser principal,
                                   @Valid @RequestBody DonateRequest request) {
        User me = userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        try {
            Transaction transaction = transactionService.donate(me.getId(), request.charityId(), request.amountPence(),
                    request.message(), Boolean.TRUE.equals(request.anonymous()));
            return DonationResponse.from(transaction);
        } catch (CharityNotFoundException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found");
        } catch (InsufficientFundsException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough funds");
        }
    }

    // UPDATE: only the logged-in user's own account; only non-null fields are changed and
    // identity fields are synced to Auth0. Balances aren't editable here: they change through transactions.
    @PatchMapping("/{id}")
    @Transactional
    public User updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request,
                           @AuthenticationPrincipal OidcUser principal) {
        User user = findOwnedOr403(id, principal);

        if (request.username() != null && !request.username().equals(user.getUsername())) {
            if (userRepository.existsByUsername(request.username())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already taken");
            }
            if (user.getAuth0Id() != null) {
                auth0Client.updateUsername(user.getAuth0Id(), request.username());
            }
            user.setUsername(request.username());
        }

        if (request.email() != null && !request.email().equals(user.getEmail())) {
            if (userRepository.existsByEmail(request.email())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
            }
            if (user.getAuth0Id() != null) {
                auth0Client.updateEmail(user.getAuth0Id(), request.email());
            }
            user.setEmail(request.email());
        }

        if (request.password() != null && !request.password().isBlank() && user.getAuth0Id() != null) {
            auth0Client.updatePassword(user.getAuth0Id(), request.password());
        }

        return userRepository.save(user);
    }

    // DELETE: only the logged-in user's own account; remove from Auth0, then locally
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> deleteUser(@PathVariable Long id, @AuthenticationPrincipal OidcUser principal) {
        User user = findOwnedOr403(id, principal);
        if (user.getAuth0Id() != null) {
            auth0Client.deleteUser(user.getAuth0Id());
        }
        userRepository.delete(user);
        return ResponseEntity.noContent().build();
    }

    // Users can only change their own account
    private User findOwnedOr403(Long id, OidcUser principal) {
        User user = findOr404(id);
        if (!principal.getSubject().equals(user.getAuth0Id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only change your own account");
        }
        return user;
    }

    private User findOr404(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
