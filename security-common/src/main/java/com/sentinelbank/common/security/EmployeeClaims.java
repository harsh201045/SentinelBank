package com.sentinelbank.common.security;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads employee details from a Keycloak access token.
 *
 * Keycloak adds a "branches" claim (from the user's groups), e.g. ["MUMBAI"].
 * Services use it for attribute-based access control: an employee may only
 * touch customers and accounts of their own branch.
 */
public final class EmployeeClaims {

    public static final String USERNAME_CLAIM = "preferred_username";
    public static final String BRANCHES_CLAIM = "branches";

    /** Branch codes are short uppercase words. Anything else in the claim is ignored. */
    private static final Pattern BRANCH_CODE = Pattern.compile("^[A-Z][A-Z_]{1,19}$");

    private EmployeeClaims() {
    }

    /** "ravi.teller" (falls back to the token subject if the claim is missing). */
    public static String username(Jwt jwt) {
        String username = jwt.getClaimAsString(USERNAME_CLAIM);
        return username != null && !username.isBlank() ? username : jwt.getSubject();
    }

    /** The branches this employee belongs to, e.g. {"MUMBAI"}. Empty if none. */
    public static Set<String> branches(Jwt jwt) {
        Object claim = jwt.getClaims().get(BRANCHES_CLAIM);
        if (!(claim instanceof Collection<?> values)) {
            return Set.of();
        }
        return values.stream()
                .filter(String.class::isInstance)
                .map(value -> ((String) value).trim().toUpperCase(Locale.ROOT))
                .filter(value -> BRANCH_CODE.matcher(value).matches())
                .collect(Collectors.toUnmodifiableSet());
    }
}
