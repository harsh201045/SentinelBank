package com.sentinelbank.threat.detection;

import java.time.Duration;

/**
 * What counts as suspicious, and how much.
 *
 * Points: 100 is the maximum score, an incident opens at 50 and above 80 the employee is
 * blocked. So no single rule blocks anyone: it takes several signs, or one that keeps repeating.
 *
 * Cooldown: once fired, the rule stays quiet for this long. Otherwise every further
 * page of one bulk download would add the full points again.
 */
public enum Rule {

    // ---- fixed rules
    BULK_ACCESS(45, Duration.ofMinutes(10)),
    MASS_DOWNLOAD(45, Duration.ofMinutes(10)),
    ODD_HOURS(20, Duration.ofHours(6)),
    VIP_SNOOPING(30, Duration.ofHours(1)),
    ACCESS_PROBING(35, Duration.ofMinutes(10)),
    PII_REVEAL_SPIKE(35, Duration.ofHours(1)),
    SEPARATION_OF_DUTIES(40, Duration.ofMinutes(10)),
    RATE_LIMITED(15, Duration.ofMinutes(10)),

    // ---- compared with the employee's own past behavior
    NEW_IP_ADDRESS(15, Duration.ofHours(1)),
    UNUSUAL_VOLUME(25, Duration.ofHours(12));

    private final int points;
    private final Duration cooldown;

    Rule(int points, Duration cooldown) {
        this.points = points;
        this.cooldown = cooldown;
    }

    public int points() {
        return points;
    }

    public Duration cooldown() {
        return cooldown;
    }
}
