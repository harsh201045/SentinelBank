package com.sentinelbank.access.review;

import java.time.Instant;
import java.util.List;

/** One review campaign, e.g. "2027-Q1", with its progress. */
public record AccessReview(long id, String name, String startedBy, Instant startedAt, Instant dueAt, int items,
                           int undecided) {

    public boolean isOverdue() {
        return undecided > 0 && Instant.now().isAfter(dueAt);
    }

    public enum Decision { KEEP, REVOKE }

    /** One role of one employee. conflictsWith: roles of the same person that break separation of duties. */
    public record Item(long id, long reviewId, String employee, String role, List<String> branches,
                       List<String> conflictsWith, Decision decision, String note, String decidedBy,
                       Instant decidedAt) {
    }
}
