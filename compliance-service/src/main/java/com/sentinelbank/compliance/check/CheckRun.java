package com.sentinelbank.compliance.check;

import java.time.Instant;

public record CheckRun(long id, String startedBy, Instant finishedAt, int employeesChecked, int newViolations,
                       int resolved, int openViolations) {
}
