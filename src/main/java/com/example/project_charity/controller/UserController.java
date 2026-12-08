package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.view.RedirectView;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final Auth0ManagementClient auth0Client;

    public UserController(UserRepository userRepository, Auth0ManagementClient auth0Client) {
        this.userRepository = userRepository;
        this.auth0Client = auth0Client;
    }

    public record UpdateUserRequest(
            @Size(max = 50) String username,
            @Email @Size(max = 100) String email,
            String password,
            Integer points) {}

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

    // CREATE: Auth0 handles sign-up/login, then redirects here (see SecurityConfig).
    // Creates the local user on first login, keyed by the Auth0 user id ("sub").
    @GetMapping("/after-login")
    @Transactional
    public RedirectView afterLogin(@AuthenticationPrincipal OidcUser principal) {
        String auth0Id = principal.getSubject();
        String email = principal.getEmail();

        if (userRepository.findByAuth0Id(auth0Id).isEmpty()) {
            // Link a pre-existing local row with the same email, otherwise create a new one
            User user = userRepository.findByEmail(email)
                    .orElseGet(() -> new User(null, uniqueUsername(principal), email, 1000));
            user.setAuth0Id(auth0Id);
            userRepository.save(user);
        }
        return new RedirectView("/api/users/me");
    }

    // READ (logged-in user)
    @GetMapping("/me")
    public User getMe(@AuthenticationPrincipal OidcUser principal) {
        return userRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    // UPDATE: only non-null fields are changed; identity fields are synced to Auth0
    @PatchMapping("/{id}")
    @Transactional
    public User updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request) {
        User user = findOr404(id);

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

        if (request.points() != null) {
            user.setPoints(request.points());
        }

        return userRepository.save(user);
    }

    // DELETE: remove from Auth0, then locally
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        User user = findOr404(id);
        if (user.getAuth0Id() != null) {
            auth0Client.deleteUser(user.getAuth0Id());
        }
        userRepository.delete(user);
        return ResponseEntity.noContent().build();
    }

    // Base the username on Auth0's nickname (or the email prefix), adding a number if it's taken
    private String uniqueUsername(OidcUser principal) {
        String base = principal.getNickName() != null ? principal.getNickName()
                : principal.getEmail().split("@")[0];
        base = base.length() > 45 ? base.substring(0, 45) : base;
        String candidate = base;
        int suffix = 1;
        while (userRepository.existsByUsername(candidate)) {
            candidate = base + suffix++;
        }
        return candidate;
    }

    private User findOr404(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
