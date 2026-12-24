package com.sentinelbank.threat.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.threat.blocklist.BlocklistService;
import com.sentinelbank.threat.blocklist.BlocklistService.BlockedUser;
import com.sentinelbank.threat.detection.ActivityRepository;
import com.sentinelbank.threat.detection.RiskScores;
import com.sentinelbank.threat.detection.RiskScores.RiskScore;
import com.sentinelbank.threat.detection.RiskSignal;
import com.sentinelbank.threat.incident.Incident;
import com.sentinelbank.threat.incident.Incident.Status;
import com.sentinelbank.threat.incident.Incident.Verdict;
import com.sentinelbank.threat.incident.IncidentRepository;
import com.sentinelbank.threat.incident.IncidentService;
import com.sentinelbank.threat.incident.ThreatExceptions.NotFoundException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/threats")
@PreAuthorize("hasAnyRole('SECURITY_ANALYST', 'ADMIN')")
public class ThreatController {

    private static final String USERNAME = "^[a-z0-9._-]{1,80}$";

    public record IncidentPage(List<Incident> content, int page, int size, long totalElements) {
    }

    /** An incident with its evidence. */
    public record IncidentDetail(Incident incident, boolean employeeBlocked, List<RiskSignal> signals) {
    }

    public record EmployeeRisk(String employee, int score, boolean blocked, List<RiskSignal> signals) {
    }

    public record ResolveRequest(@NotNull Verdict verdict, @NotBlank @Size(min = 10, max = 500) String note) {
    }

    public record ReasonRequest(@NotBlank @Size(min = 10, max = 500) String reason) {
    }

    private final IncidentService incidentService;
    private final IncidentRepository incidents;
    private final ActivityRepository activity;
    private final RiskScores scores;
    private final BlocklistService blocklist;

    public ThreatController(IncidentService incidentService, IncidentRepository incidents, ActivityRepository activity,
                            RiskScores scores, BlocklistService blocklist) {
        this.incidentService = incidentService;
        this.incidents = incidents;
        this.activity = activity;
        this.scores = scores;
        this.blocklist = blocklist;
    }

    /** GET /api/threats/incidents?status=OPEN : newest first */
    @GetMapping("/incidents")
    public IncidentPage incidents(@RequestParam(required = false) Status status,
                                  @RequestParam(required = false) @Pattern(regexp = USERNAME) String employee,
                                  @RequestParam(defaultValue = "0") @Min(0) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return new IncidentPage(incidents.search(status, employee, size, (long) page * size), page, size,
                incidents.count(status, employee));
    }

    @GetMapping("/incidents/{id}")
    public IncidentDetail incident(@PathVariable long id) {
        return detail(incidents.find(id).orElseThrow(NotFoundException::new));
    }

    /** POST /api/threats/incidents/7/resolve  {"verdict": "FALSE_POSITIVE", "note": "..."} */
    @PostMapping("/incidents/{id}/resolve")
    public IncidentDetail resolve(@PathVariable long id, @Valid @RequestBody ResolveRequest request) {
        return detail(incidentService.resolve(id, request.verdict(), request.note(),
                CurrentUser.usernameOrAnonymous()));
    }

    /** Employees with a current risk score, highest first. */
    @GetMapping("/employees")
    public List<EmployeeRisk> employees() {
        return scores.all().stream().map(this::risk).toList();
    }

    @GetMapping("/employees/{username}")
    public EmployeeRisk employee(@PathVariable @Pattern(regexp = USERNAME) String username) {
        return risk(scores.of(username));
    }

    @GetMapping("/blocked")
    public List<BlockedUser> blocked() {
        return blocklist.all();
    }

    @PostMapping("/employees/{username}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@PathVariable @Pattern(regexp = USERNAME) String username,
                      @Valid @RequestBody ReasonRequest request) {
        incidentService.block(username, request.reason(), CurrentUser.usernameOrAnonymous());
    }

    @PostMapping("/employees/{username}/unblock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@PathVariable @Pattern(regexp = USERNAME) String username,
                        @Valid @RequestBody ReasonRequest request) {
        incidentService.unblock(username, request.reason(), CurrentUser.usernameOrAnonymous());
    }

    private IncidentDetail detail(Incident incident) {
        return new IncidentDetail(incident, blocklist.isBlocked(incident.employee()),
                activity.signalsOfIncident(incident.id()));
    }

    private EmployeeRisk risk(RiskScore risk) {
        return new EmployeeRisk(risk.employee(), risk.score(), blocklist.isBlocked(risk.employee()), risk.signals());
    }
}
