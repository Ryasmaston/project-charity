package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionClient;
import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.charitycommission.CharityDetailsResponse;
import com.example.project_charity.controller.AccountController.AccountType;
import com.example.project_charity.controller.AccountController.ChooseTypeRequest;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountControllerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CharityRepository charityRepository;

    @Mock
    private AccountRoleResolver roleResolver;

    @Mock
    private CharityCommissionClient charityCommission;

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
        return controller.setAccountType(principal, new ChooseTypeRequest(AccountType.USER, null),
                new MockHttpServletRequest(), new MockHttpServletResponse());
    }

    private User savedUser() {
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void afterLoginRedirectsToHomePage() {
        assertThat(controller.afterLogin().getUrl()).isEqualTo("/");
    }

    @Test
    void chooseTypeListsBothAccountTypes() {
        assertThat(controller.chooseType().get("options")).containsExactly(AccountType.USER, AccountType.CHARITY);
    }

    @Test
    void choosingUserCreatesUserFromNicknameWith1000Pence() {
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
        assertThat(saved.getBalancePence()).isEqualTo(1000);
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
        assertThat(legacy.getBalancePence()).isEqualTo(250);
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
    void choosingTypeWhenCharityAlreadyExistsReturns409() {
        when(userRepository.findByAuth0Id("auth0|oxfam")).thenReturn(Optional.empty());
        when(charityRepository.findByAuth0Id("auth0|oxfam")).thenReturn(Optional.of(new Charity("auth0|oxfam", "Oxfam", 0)));

        assertThatThrownBy(() -> chooseUser(oidcUser("auth0|oxfam", "info@oxfam.example", null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(userRepository, never()).save(any());
        verify(charityRepository, never()).save(any());
    }

    private ResponseEntity<?> chooseCharity(Long charityNumber) {
        return controller.setAccountType(oidcUser("auth0|oxfam", "info@oxfam.example", null),
                new ChooseTypeRequest(AccountType.CHARITY, charityNumber),
                new MockHttpServletRequest(), new MockHttpServletResponse());
    }

    private static Optional<CharityDetailsResponse> details(String name) {
        return Optional.of(CharityDetailsResponse.builder().registeredNumber(202918L).name(name).build());
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    @Test
    void choosingCharityNotYetImportedLooksUpNameAndSavesNumberWithZeroPence() {
        when(charityCommission.getCharityDetails(202918L)).thenReturn(details(" OXFAM "));
        when(charityRepository.save(any(Charity.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = chooseCharity(202918L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getLocation()).hasToString("/api/charities/me");
        ArgumentCaptor<Charity> saved = ArgumentCaptor.forClass(Charity.class);
        verify(charityRepository).save(saved.capture());
        assertThat(saved.getValue().getAuth0Id()).isEqualTo("auth0|oxfam");
        assertThat(saved.getValue().getName()).isEqualTo("OXFAM");
        assertThat(saved.getValue().getCharityNumber()).isEqualTo(202918L);
        assertThat(saved.getValue().getRaisedPence()).isZero();
        verify(userRepository, never()).save(any());
    }

    @Test
    void choosingCharityWithoutNumberReturns400() {
        assertStatus(() -> chooseCharity(null), HttpStatus.BAD_REQUEST);
        verify(charityRepository, never()).save(any());
    }

    @Test
    void choosingCharityLinksTheImportedRowAndKeepsItsRaisedPence() {
        Charity imported = new Charity(null, "OXFAM", 202918L, 350);
        imported.setId(7L);
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(imported));
        when(charityRepository.save(any(Charity.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = chooseCharity(202918L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verify(charityRepository).save(imported);
        assertThat(imported.getAuth0Id()).isEqualTo("auth0|oxfam");
        assertThat(imported.getId()).isEqualTo(7L);
        assertThat(imported.getRaisedPence()).isEqualTo(350);
        verify(charityCommission, never()).getCharityDetails(anyLong());
    }

    @Test
    void choosingCharityAlreadyLinkedToAnotherLoginReturns409() {
        when(charityRepository.findByCharityNumber(202918L))
                .thenReturn(Optional.of(new Charity("auth0|someone-else", "OXFAM", 202918L, 0)));
        assertStatus(() -> chooseCharity(202918L), HttpStatus.CONFLICT);
        verify(charityRepository, never()).save(any());
    }

    @Test
    void choosingCharityWithUnknownNumberReturns404() {
        when(charityCommission.getCharityDetails(999L)).thenReturn(Optional.empty());
        assertStatus(() -> chooseCharity(999L), HttpStatus.NOT_FOUND);
        verify(charityRepository, never()).save(any());
    }

    @Test
    void choosingCharityWhenCommissionIsDownReturns503() {
        when(charityCommission.getCharityDetails(202918L))
                .thenThrow(new CharityCommissionUnavailableException("down", null));
        assertStatus(() -> chooseCharity(202918L), HttpStatus.SERVICE_UNAVAILABLE);
        verify(charityRepository, never()).save(any());
    }
}
