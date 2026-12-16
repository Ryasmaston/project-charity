package com.example.project_charity.config;

import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.security.PendingAccountRedirectFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import static com.example.project_charity.security.AccountRoleResolver.ROLE_CHARITY;
import static com.example.project_charity.security.AccountRoleResolver.ROLE_USER;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${okta.oauth2.issuer}")
    private String issuer;
    @Value("${okta.oauth2.client-id}")
    private String clientId;

    @Bean
    public SecurityFilterChain configure(HttpSecurity http,
                                         OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                // Accounts still choosing a type are kept on the home page until they've chosen
                .addFilterBefore(new PendingAccountRedirectFilter(), AuthorizationFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/images/**", "/favicon.ico", "/error").permitAll()
                        // The profile page belongs to user accounts (it always shows the logged-in user's own profile),
                        // as does the first-login welcome page that sets their causes
                        .requestMatchers("/profile", "/profile/**", "/welcome").hasAuthority(ROLE_USER)
                        // Account settings (login email and password) are for user and charity accounts
                        .requestMatchers("/account", "/account/**").hasAnyAuthority(ROLE_USER, ROLE_CHARITY)
                        .requestMatchers("/profile", "/profile/**", "/welcome", "/giving").hasAuthority(ROLE_USER)
                        // The dashboard belongs to charity accounts (it always shows the logged-in charity's own stats)
                        .requestMatchers("/dashboard", "/dashboard/**").hasAuthority(ROLE_CHARITY)
                        // Only user accounts can change, top up or delete users (ownership is checked in UserController)
                        .requestMatchers(HttpMethod.POST, "/api/users/**").hasAuthority(ROLE_USER)
                        .requestMatchers(HttpMethod.PUT, "/api/users/**").hasAuthority(ROLE_USER)
                        .requestMatchers(HttpMethod.PATCH, "/api/users/**").hasAuthority(ROLE_USER)
                        .requestMatchers(HttpMethod.DELETE, "/api/users/**").hasAuthority(ROLE_USER)
                        // Only charity accounts can change or delete charities (ownership is checked in CharitiesController)
                        .requestMatchers(HttpMethod.PATCH, "/api/charities/**").hasAuthority(ROLE_CHARITY)
                        .requestMatchers(HttpMethod.DELETE, "/api/charities/**").hasAuthority(ROLE_CHARITY)
                        .anyRequest().authenticated()
                )
                .oauth2Login(oauth2 -> oauth2
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(oidcUserService))
                        .successHandler((request, response, authentication) ->
                                response.sendRedirect("/api/account/after-login"))
                )
                .logout(logout -> logout
                        .addLogoutHandler(logoutHandler()));
        return http.build();
    }

    // Adds the account-type role (ROLE_USER / ROLE_CHARITY / ROLE_PENDING) at login
    @Bean
    public OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService(AccountRoleResolver roleResolver) {
        OidcUserService delegate = new OidcUserService();
        return request -> {
            OidcUser oidcUser = delegate.loadUser(request);
            Set<GrantedAuthority> authorities = new HashSet<>(oidcUser.getAuthorities());
            authorities.add(roleResolver.roleFor(oidcUser.getSubject()));
            return new DefaultOidcUser(authorities, oidcUser.getIdToken(), oidcUser.getUserInfo(), "sub");
        };
    }

    private LogoutHandler logoutHandler() {
        return (request, response, authentication) -> {
            try {
                String baseUrl = ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
                response.sendRedirect(issuer + "v2/logout?client_id=" + clientId + "&returnTo=" + baseUrl);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        };
    }
}
