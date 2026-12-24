package com.sentinelbank.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRoleConverterTest {

    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    @Test
    void mapsRealmRolesToSpringAuthorities() {
        Jwt jwt = jwtWithClaim("realm_access", Map.of("roles", List.of("EMPLOYEE", "TELLER")));

        assertThat(names(converter.convert(jwt))).containsExactlyInAnyOrder("ROLE_EMPLOYEE", "ROLE_TELLER");
    }

    @Test
    void tokenWithoutRealmAccessGetsNoRoles() {
        Jwt jwt = jwtWithClaim("scope", "openid");

        assertThat(converter.convert(jwt)).isEmpty();
    }

    @Test
    void malformedRolesAreIgnoredNotTrusted() {
        Jwt notAMap = jwtWithClaim("realm_access", "ADMIN");
        Jwt rolesNotAList = jwtWithClaim("realm_access", Map.of("roles", "ADMIN"));
        Jwt mixedTypes = jwtWithClaim("realm_access", Map.of("roles", List.of("TELLER", 42, "")));

        assertThat(converter.convert(notAMap)).isEmpty();
        assertThat(converter.convert(rolesNotAList)).isEmpty();
        assertThat(names(converter.convert(mixedTypes))).containsExactly("ROLE_TELLER");
    }

    private static Jwt jwtWithClaim(String name, Object value) {
        return Jwt.withTokenValue("token").header("alg", "RS256").claim(name, value).build();
    }

    private static List<String> names(Collection<GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }
}
