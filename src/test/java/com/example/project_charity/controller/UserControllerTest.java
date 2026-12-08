package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.controller.UserController.UpdateUserRequest;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.view.RedirectView;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private Auth0ManagementClient auth0Client;

    @InjectMocks
    private UserController controller;

    private User alice;

    @BeforeEach
    void setUp() {
        alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
    }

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

    private static UpdateUserRequest update(String username, String email, String password, Integer points) {
        return new UpdateUserRequest(username, email, password, points);
    }

    private void stubSaveReturnsArgument() {
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void getAllUsersReturnsEveryUser() {
        User bob = new User(2L, null, "bob", "bob@example.com", 50);
        when(userRepository.findAll()).thenReturn(List.of(alice, bob));
        assertThat(controller.getAllUsers()).containsExactly(alice, bob);
    }

    @Test
    void getUserReturnsUserWhenFound() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        assertThat(controller.getUser(1L)).isSameAs(alice);
    }

    @Test
    void getUserThrows404WhenMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.getUser(99L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void getMeReturnsUserForLoggedInSubject() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        assertThat(controller.getMe(oidcUser("auth0|alice", "alice@example.com", "alice"))).isSameAs(alice);
    }

    @Test
    void getMeThrows404WhenNoLocalUser() {
        when(userRepository.findByAuth0Id("auth0|ghost")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.getMe(oidcUser("auth0|ghost", "ghost@example.com", null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void afterLoginDoesNothingForExistingLinkedUser() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        RedirectView view = controller.afterLogin(oidcUser("auth0|alice", "alice@example.com", "alice"));
        assertThat(view.getUrl()).isEqualTo("/api/users/me");
        verify(userRepository, never()).save(any());
    }

    @Test
    void afterLoginCreatesNewUserFromNicknameWith1000Points() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("newbie")).thenReturn(false);
        RedirectView view = controller.afterLogin(oidcUser("auth0|new", "new@example.com", "newbie"));
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getAuth0Id()).isEqualTo("auth0|new");
        assertThat(saved.getValue().getUsername()).isEqualTo("newbie");
        assertThat(saved.getValue().getEmail()).isEqualTo("new@example.com");
        assertThat(saved.getValue().getPoints()).isEqualTo(1000);
        assertThat(view.getUrl()).isEqualTo("/api/users/me");
    }

    @Test
    void afterLoginFallsBackToEmailPrefixWhenNoNickname() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("jane.doe@example.com")).thenReturn(Optional.empty());
        controller.afterLogin(oidcUser("auth0|new", "jane.doe@example.com", null));
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("jane.doe");
    }

    @Test
    void afterLoginAppendsNumberWhenUsernameTaken() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("sam@example.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("sam")).thenReturn(true);
        when(userRepository.existsByUsername("sam1")).thenReturn(true);
        when(userRepository.existsByUsername("sam2")).thenReturn(false);
        controller.afterLogin(oidcUser("auth0|new", "sam@example.com", "sam"));
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("sam2");
    }

    @Test
    void afterLoginTruncatesLongNicknameTo45Chars() {
        String longName = "x".repeat(60);
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("long@example.com")).thenReturn(Optional.empty());
        controller.afterLogin(oidcUser("auth0|new", "long@example.com", longName));
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getUsername()).hasSize(45);
    }

    @Test
    void afterLoginLinksExistingLocalUserWithSameEmail() {
        User legacy = new User(5L, null, "legacy", "legacy@example.com", 250);
        when(userRepository.findByAuth0Id("auth0|legacy")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("legacy@example.com")).thenReturn(Optional.of(legacy));
        controller.afterLogin(oidcUser("auth0|legacy", "legacy@example.com", "someoneelse"));
        verify(userRepository).save(legacy);
        assertThat(legacy.getAuth0Id()).isEqualTo("auth0|legacy");
        assertThat(legacy.getUsername()).isEqualTo("legacy");
        assertThat(legacy.getPoints()).isEqualTo(250);
        verify(userRepository, never()).existsByUsername(anyString());
    }

    @Test
    void updateThrows404WhenUserMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.updateUser(99L, update("x", null, null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateUsernameSyncsToAuth0AndSaves() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByUsername("alicia")).thenReturn(false);
        stubSaveReturnsArgument();
        User result = controller.updateUser(1L, update("alicia", null, null, null));
        assertThat(result.getUsername()).isEqualTo("alicia");
        verify(auth0Client).updateUsername("auth0|alice", "alicia");
        verify(auth0Client, never()).updateEmail(anyString(), anyString());
        verify(auth0Client, never()).updatePassword(anyString(), anyString());
    }

    @Test
    void updateUsernameRejectsTakenUsernameWith409() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByUsername("bob")).thenReturn(true);

        assertThatThrownBy(() -> controller.updateUser(1L, update("bob", null, null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).save(any());
        assertThat(alice.getUsername()).isEqualTo("alice");
    }

    @Test
    void updateWithSameUsernameIsNoOpForUsername() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        controller.updateUser(1L, update("alice", null, null, null));
        verify(userRepository, never()).existsByUsername(anyString());
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateEmailSyncsToAuth0AndSaves() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        stubSaveReturnsArgument();
        User result = controller.updateUser(1L, update(null, "new@example.com", null, null));
        assertThat(result.getEmail()).isEqualTo("new@example.com");
        verify(auth0Client).updateEmail("auth0|alice", "new@example.com");
    }

    @Test
    void updateEmailRejectsTakenEmailWith409() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(true);

        assertThatThrownBy(() -> controller.updateUser(1L, update(null, "bob@example.com", null, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).save(any());
    }

    @Test
    void updatePasswordOnlyCallsAuth0() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        controller.updateUser(1L, update(null, null, "S3cret!pass", null));
        verify(auth0Client).updatePassword("auth0|alice", "S3cret!pass");
    }

    @Test
    void blankPasswordIsIgnored() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        controller.updateUser(1L, update(null, null, "   ", null));
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updatePointsOnlyChangesPoints() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        User result = controller.updateUser(1L, update(null, null, null, 42));
        assertThat(result.getPoints()).isEqualTo(42);
        assertThat(result.getUsername()).isEqualTo("alice");
        assertThat(result.getEmail()).isEqualTo("alice@example.com");
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateUserWithoutAuth0IdSkipsAuth0Sync() {
        User local = new User(3L, null, "local", "local@example.com", 10);
        when(userRepository.findById(3L)).thenReturn(Optional.of(local));
        stubSaveReturnsArgument();
        User result = controller.updateUser(3L, update("local2", "local2@example.com", "pw", null));
        assertThat(result.getUsername()).isEqualTo("local2");
        assertThat(result.getEmail()).isEqualTo("local2@example.com");
        verifyNoInteractions(auth0Client);
    }

    @Test
    void deleteRemovesFromAuth0ThenLocally() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        ResponseEntity<Void> response = controller.deleteUser(1L);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        var order = inOrder(auth0Client, userRepository);
        order.verify(auth0Client).deleteUser("auth0|alice");
        order.verify(userRepository).delete(alice);
    }

    @Test
    void deleteUserWithoutAuth0IdOnlyDeletesLocally() {
        User local = new User(3L, null, "local", "local@example.com", 10);
        when(userRepository.findById(3L)).thenReturn(Optional.of(local));
        controller.deleteUser(3L);
        verifyNoInteractions(auth0Client);
        verify(userRepository).delete(local);
    }

    @Test
    void deleteThrows404WhenUserMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.deleteUser(99L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).delete(any());
    }
}
