package com.example.project_charity.controller;

import com.example.project_charity.controller.AccountController.AccountType;
import com.example.project_charity.controller.AccountController.ChooseTypeRequest;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountControllerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountRoleResolver roleResolver;

    @InjectMocks
    private AccountController controller;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);

    private static OidcUser oidcUser(String sub, String email, String nickname) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", sub);
        claims.put("email", email);
        if (nickname != null) {
            claims.put("nickname", nickname);
        }
        OidcIdToken token = new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60), claims);
        return new DefaultOidcUser(List.of(), token);
    }

    private ResponseEntity<?> chooseUser(OidcUser principal) {
        return controller.setAccountType(principal, new ChooseTypeRequest(AccountType.USER),
                new MockHttpServletRequest(), new MockHttpServletResponse());
    }

    private User savedUser() {
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void afterLoginRedirectsExistingUserToMe() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        assertThat(controller.afterLogin(oidcUser("auth0|alice", "alice@example.com", "alice")).getUrl())
                .isEqualTo("/api/users/me");
        verify(userRepository, never()).save(any());
    }

    @Test
    void afterLoginRedirectsNewLoginToChooseType() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        assertThat(controller.afterLogin(oidcUser("auth0|new", "new@example.com", "newbie")).getUrl())
                .isEqualTo("/api/account/choose-type");
        verify(userRepository, never()).save(any());
    }

    @Test
    void chooseTypeListsBothAccountTypes() {
        assertThat(controller.chooseType().get("options")).containsExactly(AccountType.USER, AccountType.CHARITY);
    }

    @Test
    void choosingUserCreatesUserFromNicknameWith1000Points() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("newbie")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = chooseUser(oidcUser("auth0|new", "new@example.com", "newbie"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getLocation()).hasToString("/api/users/me");
        User saved = savedUser();
        assertThat(saved.getAuth0Id()).isEqualTo("auth0|new");
        assertThat(saved.getUsername()).isEqualTo("newbie");
        assertThat(saved.getEmail()).isEqualTo("new@example.com");
        assertThat(saved.getPoints()).isEqualTo(1000);
    }

    @Test
    void choosingUserFallsBackToEmailPrefixWhenNoNickname() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("jane.doe@example.com")).thenReturn(Optional.empty());
        chooseUser(oidcUser("auth0|new", "jane.doe@example.com", null));
        assertThat(savedUser().getUsername()).isEqualTo("jane.doe");
    }

    @Test
    void choosingUserAppendsNumberWhenUsernameTaken() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("sam@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("sam")).thenReturn(true);
        when(userRepository.existsByUsername("sam1")).thenReturn(true);
        when(userRepository.existsByUsername("sam2")).thenReturn(false);
        chooseUser(oidcUser("auth0|new", "sam@example.com", "sam"));
        assertThat(savedUser().getUsername()).isEqualTo("sam2");
    }

    @Test
    void choosingUserTruncatesLongNicknameTo45Chars() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("long@example.com")).thenReturn(Optional.empty());
        chooseUser(oidcUser("auth0|new", "long@example.com", "x".repeat(60)));
        assertThat(savedUser().getUsername()).hasSize(45);
    }

    @Test
    void choosingUserLinksExistingUnlinkedUserWithSameEmail() {
        User legacy = new User(5L, null, "legacy", "legacy@example.com", 250);
        when(userRepository.findByAuth0Id("auth0|legacy")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("legacy@example.com")).thenReturn(Optional.of(legacy));
        chooseUser(oidcUser("auth0|legacy", "legacy@example.com", "someoneelse"));
        verify(userRepository).save(legacy);
        assertThat(legacy.getAuth0Id()).isEqualTo("auth0|legacy");
        assertThat(legacy.getUsername()).isEqualTo("legacy");
        assertThat(legacy.getPoints()).isEqualTo(250);
        verify(userRepository, never()).existsByUsername(anyString());
    }

    @Test
    void choosingUserRejectsEmailAlreadyLinkedToAnotherLoginWith409() {
        when(userRepository.findByAuth0Id("auth0|other")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> chooseUser(oidcUser("auth0|other", "alice@example.com", "alice")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(userRepository, never()).save(any());
        assertThat(alice.getAuth0Id()).isEqualTo("auth0|alice");
    }

    @Test
    void choosingTypeWhenAccountAlreadyExistsReturns409() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> chooseUser(oidcUser("auth0|alice", "alice@example.com", "alice")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(userRepository, never()).save(any());
    }

    @Test
    void choosingCharityIsNotImplementedYet() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.setAccountType(oidcUser("auth0|new", "c@example.com", null),
                new ChooseTypeRequest(AccountType.CHARITY), new MockHttpServletRequest(), new MockHttpServletResponse()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_IMPLEMENTED));
        verify(userRepository, never()).save(any());
    }
}
