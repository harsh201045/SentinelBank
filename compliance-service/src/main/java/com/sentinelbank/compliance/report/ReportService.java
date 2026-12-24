package com.sentinelbank.compliance.report;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.compliance.ComplianceExceptions.InvalidPeriodException;
import com.sentinelbank.compliance.check.CheckRun;
import com.sentinelbank.compliance.check.ComplianceRules;
import com.sentinelbank.compliance.check.ViolationRepository;
import com.sentinelbank.compliance.config.ComplianceEventPublisher;
import com.sentinelbank.compliance.history.EmployeeHistory;

@Service
public class ReportService {

    private static final int MAX_DAYS = 366;

    /** sha256 is also in the audit log, so a copy of the PDF can later be proven to be unchanged. */
    public record Report(byte[] pdf, String sha256) {
    }

    private final ViolationRepository violations;
    private final EmployeeHistory history;
    private final ComplianceEventPublisher events;

    public ReportService(ViolationRepository violations, EmployeeHistory history, ComplianceEventPublisher events) {
        this.violations = violations;
        this.history = history;
        this.events = events;
    }

    /** Both days are included. REPEATABLE_READ: a check that finishes meanwhile can't make the numbers contradict. */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Report create(LocalDate from, LocalDate to, String username) {
        LocalDate today = LocalDate.now(ComplianceRules.ZONE);
        if (to.isBefore(from) || from.isAfter(today) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidPeriodException("'from' must not be after 'to' or in the future, and a report covers at most "
                    + MAX_DAYS + " days");
        }
        Instant start = from.atStartOfDay(ComplianceRules.ZONE).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(ComplianceRules.ZONE).toInstant();
        List<CheckRun> runs = violations.runsBetween(start, end);
        long checkedDays = runs.stream().map(run -> run.finishedAt().atZone(ComplianceRules.ZONE).toLocalDate())
                .distinct().count();
        LocalDate lastDay = to.isAfter(today) ? today : to;

        byte[] pdf = PdfReport.write(new ReportData(from, to, username, Instant.now(), history.monitoringSince(),
                checkedDays, ChronoUnit.DAYS.between(from, lastDay) + 1,
                violations.latestRuns(1).stream().findFirst().orElse(null), violations.open(),
                violations.foundBetween(start, end), history.roleChanges(start, end)));
        String sha256 = sha256(pdf);
        // Same transaction: a report that can't be recorded isn't handed out
        events.reportDownloaded(username, from + " to " + to, Map.of("sha256", sha256));
        return new Report(pdf, sha256);
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }
}
