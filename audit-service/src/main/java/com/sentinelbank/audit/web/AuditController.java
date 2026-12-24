package com.sentinelbank.audit.web;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.sentinelbank.audit.chain.AuditEntry;
import com.sentinelbank.audit.chain.AuditEntryRepository;
import com.sentinelbank.audit.chain.AuditEntryRepository.AuditFilter;
import com.sentinelbank.audit.chain.ChainVerifier;
import com.sentinelbank.audit.chain.ChainVerifier.ChainReport;
import com.sentinelbank.audit.chain.ChainVerifier.Checkpoint;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** Read-only. No endpoint can add, change or delete an audit entry. */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasAnyRole('AUDITOR', 'SECURITY_ANALYST', 'ADMIN')")
public class AuditController {

    public record AuditPage(List<AuditEntry> content, int page, int size, long totalElements) {
    }

    private final AuditEntryRepository entries;
    private final ChainVerifier verifier;
    private final AuditAccessRecorder recorder;

    public AuditController(AuditEntryRepository entries, ChainVerifier verifier, AuditAccessRecorder recorder) {
        this.entries = entries;
        this.verifier = verifier;
        this.recorder = recorder;
    }

    /** GET /api/audit/logs?actor=ravi.teller&action=VIEW_CUSTOMER&from=2026-12-24T00:00:00Z : newest first */
    @GetMapping("/logs")
    public AuditPage search(@RequestParam(required = false) String actor,
                            @RequestParam(required = false) String action,
                            @RequestParam(required = false) String outcome,
                            @RequestParam(required = false) String resourceId,
                            @RequestParam(required = false) String branch,
                            @RequestParam(required = false) String correlationId,
                            @RequestParam(required = false) Instant from,
                            @RequestParam(required = false) Instant to,
                            @RequestParam(defaultValue = "0") @Min(0) int page,
                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        AuditFilter filter = new AuditFilter(actor, action, outcome, resourceId, branch, correlationId, from, to);
        AuditPage result = new AuditPage(entries.search(filter, size, (long) page * size), page, size,
                entries.count(filter));

        // What they searched for matters: an analyst looking up their own name is worth knowing about
        Map<String, Object> details = new LinkedHashMap<>();
        putIfPresent(details, "actor", actor);
        putIfPresent(details, "action", action);
        putIfPresent(details, "outcome", outcome);
        putIfPresent(details, "resourceId", resourceId);
        putIfPresent(details, "branch", branch);
        putIfPresent(details, "correlationId", correlationId);
        putIfPresent(details, "from", from);
        putIfPresent(details, "to", to);
        details.put("page", page);
        details.put("recordCount", result.content().size());
        recorder.success("SEARCH_AUDIT_LOG", "audit-log", "*", details);
        return result;
    }

    /** GET /api/audit/logs/42 */
    @GetMapping("/logs/{sequence}")
    public AuditEntry get(@PathVariable @Positive long sequence) {
        AuditEntry entry = entries.findBySequence(sequence)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        recorder.success("VIEW_AUDIT_ENTRY", "audit-log", Long.toString(sequence), Map.of());
        return entry;
    }

    /**
     * GET /api/audit/verify : recalculates the whole chain.
     * Optional: ?checkpointSequence=..&checkpointHash=.. (headSequence and headHash of an earlier
     * verification) also proves that nothing recorded up to then was cut off the end.
     */
    @GetMapping("/verify")
    @PreAuthorize("hasAnyRole('AUDITOR', 'ADMIN')")
    public ChainReport verify(@RequestParam(required = false) @Positive Long checkpointSequence,
                              @RequestParam(required = false) @Pattern(regexp = "^[0-9a-f]{64}$") String checkpointHash) {
        if ((checkpointSequence == null) != (checkpointHash == null)) {
            throw new IllegalArgumentException("Send checkpointSequence and checkpointHash together");
        }
        ChainReport report = verifier.verify(
                checkpointSequence != null ? new Checkpoint(checkpointSequence, checkpointHash) : null);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("valid", report.valid());
        details.put("entriesChecked", report.entriesChecked());
        putIfPresent(details, "problem", report.problem());
        putIfPresent(details, "brokenAtSequence", report.brokenAtSequence());
        recorder.success("VERIFY_AUDIT_CHAIN", "audit-log", "*", details);
        return report;
    }

    private static void putIfPresent(Map<String, Object> details, String name, Object value) {
        if (value != null) {
            details.put(name, value);
        }
    }
}
