package com.sentinelbank.compliance.web;

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.compliance.check.CheckRun;
import com.sentinelbank.compliance.check.ComplianceCheckService;
import com.sentinelbank.compliance.check.Violation;
import com.sentinelbank.compliance.check.ViolationRepository;
import com.sentinelbank.compliance.report.ReportService;
import com.sentinelbank.compliance.report.ReportService.Report;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/compliance")
public class ComplianceController {

    public enum Status { OPEN, RESOLVED }

    private final ComplianceCheckService checks;
    private final ViolationRepository violations;
    private final ReportService reports;

    public ComplianceController(ComplianceCheckService checks, ViolationRepository violations, ReportService reports) {
        this.checks = checks;
        this.violations = violations;
        this.reports = reports;
    }

    @GetMapping("/violations")
    public List<Violation> violations(@RequestParam(required = false) Status status,
                                      @RequestParam(required = false) String employee,
                                      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
                                      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return violations.search(status == null ? null : status == Status.OPEN, employee, page, size);
    }

    @GetMapping("/checks")
    public List<CheckRun> checks() {
        return violations.latestRuns(50);
    }

    /** Checks now instead of waiting for the next morning, e.g. after fixing something. */
    @PostMapping("/checks")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CheckRun check() {
        return checks.run(CurrentUser.employee().username());
    }

    /** GET /api/compliance/report?from=2026-12-01&to=2026-12-31 */
    @GetMapping("/report")
    public ResponseEntity<byte[]> report(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        Report report = reports.create(from, to, CurrentUser.employee().username());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("compliance-" + from + "-to-" + to + ".pdf").build().toString())
                .header("X-Report-SHA256", report.sha256())
                .body(report.pdf());
    }
}
