package com.sentinelbank.common.security;

/** Where threat detection writes the blocked employees, and the gateway looks them up. */
public final class Blocklist {

    /** A Redis set of usernames. */
    public static final String REDIS_KEY = "sentinelbank:blocked-users";

    private Blocklist() {
    }
}
