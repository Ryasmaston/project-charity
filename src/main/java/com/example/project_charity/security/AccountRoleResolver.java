package com.example.project_charity.security;

import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * Works out which account type a logged-in Auth0 identity has, as a Spring Security role.
 * ROLE_USER: has a row in users. ROLE_CHARITY: has a row in charities.
 * ROLE_PENDING: logged in but hasn't chosen an account type yet.
 */
@Component
public class AccountRoleResolver {

    public static final String ROLE_USER = "ROLE_USER";
    public static final String ROLE_CHARITY = "ROLE_CHARITY";
    public static final String ROLE_PENDING = "ROLE_PENDING";

    private final UserRepository userRepository;
    private final CharityRepository charityRepository;

    public AccountRoleResolver(UserRepository userRepository, CharityRepository charityRepository) {
        this.userRepository = userRepository;
        this.charityRepository = charityRepository;
    }

    public GrantedAuthority roleFor(String auth0Id) {
        if (userRepository.findByAuth0Id(auth0Id).isPresent()) {
            return new SimpleGrantedAuthority(ROLE_USER);
        }
        if (charityRepository.findByAuth0Id(auth0Id).isPresent()) {
            return new SimpleGrantedAuthority(ROLE_CHARITY);
        }
        return new SimpleGrantedAuthority(ROLE_PENDING);
    }
}
