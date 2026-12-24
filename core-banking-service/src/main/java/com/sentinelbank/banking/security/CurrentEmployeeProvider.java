package com.sentinelbank.banking.security;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.sentinelbank.common.security.EmployeeClaims;
import com.sentinelbank.common.web.CurrentUser;

@Component
public class CurrentEmployeeProvider {

    private static final String ROLE_PREFIX = "ROLE_";

    public CurrentEmployee get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            throw new AccessDeniedException("No authenticated employee");
        }
        Set<String> roles = jwtAuth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .collect(Collectors.toUnmodifiableSet());
        return new CurrentEmployee(
                EmployeeClaims.username(jwtAuth.getToken()),
                roles,
                EmployeeClaims.branches(jwtAuth.getToken()));
    }

    /** Username if someone is logged in, otherwise "anonymous". Never throws. */
    public String usernameOrAnonymous() {
        return CurrentUser.usernameOrAnonymous();
    }
}
