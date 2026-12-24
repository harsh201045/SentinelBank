package com.sentinelbank.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class EmployeeClaimsTest {

    @Test
    void readsUsernameAndBranches() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("uuid-123")
                .claim("preferred_username", "ravi.teller")
                .claim("branches", List.of("MUMBAI", "pune"))
                .build();

        assertThat(EmployeeClaims.username(jwt)).isEqualTo("ravi.teller");
        assertThat(EmployeeClaims.branches(jwt)).containsExactlyInAnyOrder("MUMBAI", "PUNE");
    }

    @Test
    void fallsBackToSubjectWhenUsernameMissing() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("uuid-123").build();

        assertThat(EmployeeClaims.username(jwt)).isEqualTo("uuid-123");
        assertThat(EmployeeClaims.branches(jwt)).isEmpty();
    }

    @Test
    void ignoresMalformedBranchValues() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("x")
                .claim("branches", List.of("MUMBAI", "", "DROP TABLE;", 7, "/PUNE"))
                .build();

        assertThat(EmployeeClaims.branches(jwt)).containsExactly("MUMBAI");
    }
}
