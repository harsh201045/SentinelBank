package com.sentinelbank.compliance.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.sentinelbank.compliance.check.CheckRun;
import com.sentinelbank.compliance.check.Violation;
import com.sentinelbank.compliance.history.EmployeeHistory.RoleChange;

/** Everything in a report. checkedDays of daysInPeriod: gaps in the checks are shown, not hidden. */
public record ReportData(LocalDate from, LocalDate to, String createdBy, Instant createdAt, Instant monitoringSince,
                         long checkedDays, long daysInPeriod, CheckRun latestRun, List<Violation> open,
                         List<Violation> found, List<RoleChange> roleChanges) {
}
