package com.example.project_charity.controller;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.view.RedirectView;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/account")
public class AccountController {

    public enum AccountType { USER, CHARITY }

    public record ChooseTypeRequest(@NotNull AccountType type) {}

    private final UserRepository userRepository;
    private final AccountRoleResolver roleResolver;
    private final SecurityContextRepository securityContextRepository = new DelegatingSecurityContextRepository(
            new RequestAttributeSecurityContextRepository(), new HttpSessionSecurityContextRepository());

    public AccountController(UserRepository userRepository, AccountRoleResolver roleResolver) {
        this.userRepository = userRepository;
        this.roleResolver = roleResolver;
    }

    // Send the person to their account, or to choose an account type on first login
    @GetMapping("/after-login")
    public RedirectView afterLogin(@AuthenticationPrincipal OidcUser principal) {
        if (userRepository.findByAuth0Id(principal.getSubject()).isPresent()) {
            return new RedirectView("/api/users/me");
        }
        // TODO (charity): if CharityRepository has this auth0Id, redirect to /api/charities/me
        return new RedirectView("/api/account/choose-type");
    }

    @GetMapping("/choose-type")
    public Map<String, List<AccountType>> chooseType() {
        return Map.of("options", List.of(AccountType.values()));
    }

    // CREATE: makes the local account for the chosen type, keyed by the Auth0 user id ("sub")
    @PostMapping("/type")
    @Transactional
    public ResponseEntity<?> setAccountType(@AuthenticationPrincipal OidcUser principal,
                                            @Valid @RequestBody ChooseTypeRequest request,
                                            HttpServletRequest httpRequest,
                                            HttpServletResponse httpResponse) {
        String auth0Id = principal.getSubject();
        if (userRepository.findByAuth0Id(auth0Id).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account already exists");
        }
        // TODO (charity): also 409 if CharityRepository has this auth0Id

        if (request.type() == AccountType.CHARITY) {
            // TODO (charity): create the Charity row here and return it with Location /api/charities/me
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Charity accounts are not available yet");
        }

        // Link a pre-existing local row with the same email, otherwise create a new one
        User user = userRepository.findByEmail(principal.getEmail())
                .orElseGet(() -> new User(null, uniqueUsername(principal), principal.getEmail(), 1000));
        if (user.getAuth0Id() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        user.setAuth0Id(auth0Id);
        User saved = userRepository.save(user);

        refreshRole(auth0Id, httpRequest, httpResponse);
        return ResponseEntity.created(URI.create("/api/users/me")).body(saved);
    }

    // Roles are worked out at login, so swap ROLE_PENDING for the new role in the current session
    private void refreshRole(String auth0Id, HttpServletRequest request, HttpServletResponse response) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (!(current instanceof OAuth2AuthenticationToken token) || !(token.getPrincipal() instanceof OidcUser oidcUser)) {
            return;
        }
        Set<GrantedAuthority> authorities = new HashSet<>();
        for (GrantedAuthority authority : token.getAuthorities()) {
            if (!authority.getAuthority().startsWith("ROLE_")) {
                authorities.add(authority);
            }
        }
        authorities.add(roleResolver.roleFor(auth0Id));

        OidcUser updatedUser = new DefaultOidcUser(authorities, oidcUser.getIdToken(), oidcUser.getUserInfo(), "sub");
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new OAuth2AuthenticationToken(updatedUser, authorities, token.getAuthorizedClientRegistrationId()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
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
}
