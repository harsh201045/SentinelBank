package com.sentinelbank.banking.security;

import java.util.Set;

/** The logged-in employee, built from their (already validated) access token. */
public record CurrentEmployee(String username, Set<String> roles, Set<String> branches) {

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean belongsTo(String branch) {
        return branches.contains(branch);
    }
}
