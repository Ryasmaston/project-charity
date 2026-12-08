package com.example.project_charity.security;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountRoleResolverTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CharityRepository charityRepository;

    @InjectMocks
    private AccountRoleResolver resolver;

    @Test
    void existingUserGetsUserRole() {
        when(userRepository.findByAuth0Id("auth0|alice"))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        assertThat(resolver.roleFor("auth0|alice").getAuthority()).isEqualTo(AccountRoleResolver.ROLE_USER);
    }

    @Test
    void existingCharityGetsCharityRole() {
        when(userRepository.findByAuth0Id("auth0|oxfam")).thenReturn(Optional.empty());
        when(charityRepository.findByAuth0Id("auth0|oxfam"))
                .thenReturn(Optional.of(new Charity("auth0|oxfam", "Oxfam", 0)));
        assertThat(resolver.roleFor("auth0|oxfam").getAuthority()).isEqualTo(AccountRoleResolver.ROLE_CHARITY);
    }

    @Test
    void unknownLoginIsPending() {
        when(userRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        when(charityRepository.findByAuth0Id("auth0|new")).thenReturn(Optional.empty());
        assertThat(resolver.roleFor("auth0|new").getAuthority()).isEqualTo(AccountRoleResolver.ROLE_PENDING);
    }
}
