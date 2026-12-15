package com.example.project_charity.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

// An account that hasn't chosen a type yet (ROLE_PENDING) sees only the home page, where it chooses one: any other page
// sends it back there. APIs (which the home page's onboarding uses), static files, login and logout are left alone.
// Runs in the security chain before authorisation (SecurityConfig), so it redirects rather than refusing pages like /profile.
public class PendingAccountRedirectFilter extends OncePerRequestFilter {

    private static final List<String> ALLOWED_PREFIXES = List.of(
            "/api/", "/css/", "/js/", "/images/", "/error", "/logout", "/login", "/oauth2/", "/favicon");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isPending() && "GET".equals(request.getMethod()) && !allowed(request.getRequestURI())) {
            response.sendRedirect("/");
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean allowed(String path) {
        return path.equals("/") || ALLOWED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private static boolean isPending() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> AccountRoleResolver.ROLE_PENDING.equals(a.getAuthority()));
    }
}
