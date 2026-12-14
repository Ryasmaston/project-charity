package com.example.project_charity.controller;

import com.example.project_charity.auth0.Auth0ManagementClient;
import com.example.project_charity.controller.UserController.UpdateUserRequest;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.service.CharityNotFoundException;
import com.example.project_charity.service.InsufficientFundsException;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    @Mock
    private UserService userService;

    @Mock
    private TransactionService transactionService;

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

    private static UpdateUserRequest update(String username, String email, String password) {
        return new UpdateUserRequest(username, email, password);
    }

    private static final OidcUser ALICE_LOGIN = oidcUser("auth0|alice", "alice@example.com", "alice");

    private void stubSaveReturnsArgument() {
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void topUpTopsUpTheLoggedInUser() {
        User toppedUp = new User(1L, "auth0|alice", "alice", "alice@example.com", 1250);
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(userService.topUp(1L, 250)).thenReturn(toppedUp);

        User result = controller.topUp(ALICE_LOGIN, new UserController.TopUpRequest(250));

        assertThat(result.getBalancePence()).isEqualTo(1250);
        verify(userService).topUp(1L, 250);
    }

    @Test
    void topUpWithoutLocalAccountReturns404() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.topUp(ALICE_LOGIN, new UserController.TopUpRequest(250)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(userService);
    }

    @Test
    void donateReturnsSummaryOfTheDonation() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        Charity charity = new Charity();
        charity.setId(2L);
        charity.setName("Save the Owls");
        alice.setBalancePence(700);
        Transaction transaction = new Transaction(alice, charity, 300);
        transaction.setId(10L);
        when(transactionService.donate(1L, 2L, 300, null, false)).thenReturn(transaction);

        UserController.DonationResponse result =
                controller.donate(ALICE_LOGIN, new UserController.DonateRequest(2L, 300));

        assertThat(result.transactionId()).isEqualTo(10L);
        assertThat(result.charityId()).isEqualTo(2L);
        assertThat(result.charityName()).isEqualTo("Save the Owls");
        assertThat(result.amountPence()).isEqualTo(300);
        assertThat(result.balancePenceRemaining()).isEqualTo(700);
        assertThat(result.createdAt()).isEqualTo(transaction.getCreatedAt());
    }

    @Test
    void donateWithoutLocalAccountReturns404() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.donate(ALICE_LOGIN, new UserController.DonateRequest(2L, 300)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(transactionService);
    }

    @Test
    void donateToUnknownCharityReturns404() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(transactionService.donate(1L, 99L, 300, null, false)).thenThrow(new CharityNotFoundException("Charity not found: 99"));

        assertThatThrownBy(() -> controller.donate(ALICE_LOGIN, new UserController.DonateRequest(99L, 300)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void donateWithNotEnoughFundsReturns409() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
        when(transactionService.donate(1L, 2L, 5000, null, false)).thenThrow(new InsufficientFundsException("Not enough funds"));

        assertThatThrownBy(() -> controller.donate(ALICE_LOGIN, new UserController.DonateRequest(2L, 5000)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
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
    void updateThrows404WhenUserMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.updateUser(99L, update("x", null, null), ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateUsernameSyncsToAuth0AndSaves() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByUsername("alicia")).thenReturn(false);
        stubSaveReturnsArgument();
        User result = controller.updateUser(1L, update("alicia", null, null), ALICE_LOGIN);
        assertThat(result.getUsername()).isEqualTo("alicia");
        verify(auth0Client).updateUsername("auth0|alice", "alicia");
        verify(auth0Client, never()).updateEmail(anyString(), anyString());
        verify(auth0Client, never()).updatePassword(anyString(), anyString());
    }

    @Test
    void updateUsernameRejectsTakenUsernameWith409() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByUsername("bob")).thenReturn(true);

        assertThatThrownBy(() -> controller.updateUser(1L, update("bob", null, null), ALICE_LOGIN))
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
        controller.updateUser(1L, update("alice", null, null), ALICE_LOGIN);
        verify(userRepository, never()).existsByUsername(anyString());
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateEmailSyncsToAuth0AndSaves() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        stubSaveReturnsArgument();
        User result = controller.updateUser(1L, update(null, "new@example.com", null), ALICE_LOGIN);
        assertThat(result.getEmail()).isEqualTo("new@example.com");
        verify(auth0Client).updateEmail("auth0|alice", "new@example.com");
    }

    @Test
    void updateEmailRejectsTakenEmailWith409() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(true);

        assertThatThrownBy(() -> controller.updateUser(1L, update(null, "bob@example.com", null), ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).save(any());
    }

    @Test
    void updatePasswordOnlyCallsAuth0() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        controller.updateUser(1L, update(null, null, "S3cret!pass"), ALICE_LOGIN);
        verify(auth0Client).updatePassword("auth0|alice", "S3cret!pass");
    }

    @Test
    void blankPasswordIsIgnored() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubSaveReturnsArgument();
        controller.updateUser(1L, update(null, null, "   "), ALICE_LOGIN);
        verifyNoInteractions(auth0Client);
    }

    @Test
    void updateAnotherUsersAccountThrows403() {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 50);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        assertThatThrownBy(() -> controller.updateUser(2L, update("hacked", null, null), ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).save(any());
        assertThat(bob.getUsername()).isEqualTo("bob");
    }

    @Test
    void updateUnlinkedUserThrows403() {
        User local = new User(3L, null, "local", "local@example.com", 10);
        when(userRepository.findById(3L)).thenReturn(Optional.of(local));

        assertThatThrownBy(() -> controller.updateUser(3L, update("local2", null, null), ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(userRepository, never()).save(any());
    }

    @Test
    void deleteRemovesFromAuth0ThenLocally() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        ResponseEntity<Void> response = controller.deleteUser(1L, ALICE_LOGIN);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        var order = inOrder(auth0Client, userRepository);
        order.verify(auth0Client).deleteUser("auth0|alice");
        order.verify(userRepository).delete(alice);
    }

    @Test
    void deleteAnotherUsersAccountThrows403() {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 50);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));

        assertThatThrownBy(() -> controller.deleteUser(2L, ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).delete(any());
    }

    @Test
    void deleteThrows404WhenUserMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.deleteUser(99L, ALICE_LOGIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(auth0Client);
        verify(userRepository, never()).delete(any());
    }
}
