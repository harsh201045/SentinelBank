package com.sentinelbank.common.web;

import java.util.Set;

/** The logged-in employee, from their (already validated) access token. */
public record Employee(String username, Set<String> roles, Set<String> branches) {

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
