package com.sentinelbank.common.web;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.sentinelbank.common.security.EmployeeClaims;

/** Who is making the current request, according to their (already validated) access token. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** Username if someone is logged in, otherwise "anonymous". Never throws. */
    public static String usernameOrAnonymous() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof JwtAuthenticationToken jwtAuth
                ? EmployeeClaims.username(jwtAuth.getToken())
                : "anonymous";
    }

    /** Username, roles and branches of the logged-in employee. */
    public static Employee employee() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            throw new AccessDeniedException("No authenticated employee");
        }
        Set<String> roles = jwtAuth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .collect(Collectors.toUnmodifiableSet());
        return new Employee(EmployeeClaims.username(jwtAuth.getToken()), roles,
                EmployeeClaims.branches(jwtAuth.getToken()));
    }
}
