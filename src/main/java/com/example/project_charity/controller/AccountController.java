package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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

    // charityNumber (Charity Commission registered number) is required for CHARITY; USER takes its username from Auth0
    public record ChooseTypeRequest(@NotNull AccountType type, @Positive Long charityNumber) {}

    private final UserRepository userRepository;
    private final CharityRepository charityRepository;
    private final AccountRoleResolver roleResolver;
    private final CharityCommissionClient charityCommission;
    private final SecurityContextRepository securityContextRepository = new DelegatingSecurityContextRepository(
            new RequestAttributeSecurityContextRepository(), new HttpSessionSecurityContextRepository());

    public AccountController(UserRepository userRepository, CharityRepository charityRepository,
                             AccountRoleResolver roleResolver, CharityCommissionClient charityCommission) {
        this.userRepository = userRepository;
        this.charityRepository = charityRepository;
        this.roleResolver = roleResolver;
        this.charityCommission = charityCommission;
    }

    // Send everyone to the home page; it works out the account type (user, charity or none yet)
    @GetMapping("/after-login")
    public RedirectView afterLogin() {
        return new RedirectView("/");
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
        if (userRepository.findByAuth0Id(auth0Id).isPresent() || charityRepository.findByAuth0Id(auth0Id).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account already exists");
        }

        if (request.type() == AccountType.CHARITY) {
            Charity saved = createCharity(auth0Id, request.charityNumber());
            refreshRole(auth0Id, httpRequest, httpResponse);
            return ResponseEntity.created(URI.create("/api/charities/me")).body(saved);
        }

        // Link a pre-existing local row with the same email, otherwise create a new one
        User user = userRepository.findByEmail(principal.getEmail())
                .orElseGet(() -> new User(null, uniqueUsername(principal), principal.getEmail(), 1000)); // £10.00, in pence
        if (user.getAuth0Id() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        user.setAuth0Id(auth0Id);
        User saved = userRepository.save(user);

        refreshRole(auth0Id, httpRequest, httpResponse);
        return ResponseEntity.created(URI.create("/api/users/me")).body(saved);
    }

    // Looks the registered number up with the Charity Commission for the charity's name.
    // Charities start with £0: they receive money from users' transactions
    // Links the charity's row from the register extract to this login. A charity the extract doesn't have yet
    // (first import still running, or newly registered) is checked with the Charity Commission and added.
    // The row keeps any points it has already received.
    private Charity createCharity(String auth0Id, Long charityNumber) {
        if (charityNumber == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A charity needs its registered charity number");
        }
        Charity charity = charityRepository.findByCharityNumber(charityNumber)
                .orElseGet(() -> new Charity(null, registeredName(charityNumber), charityNumber, 0));
        if (charity.getAuth0Id() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Charity number already registered");
        }
        charity.setAuth0Id(auth0Id);
        return charityRepository.save(charity);
    }

    private String registeredName(Long charityNumber) {
        try {
            return charityCommission.getCharityDetails(charityNumber)
                    .map(CharityDetailsResponse::name)
                    .map(String::trim)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "No registered charity with number " + charityNumber));
        } catch (CharityCommissionUnavailableException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Couldn't reach the Charity Commission, please try again later", e);
        }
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
