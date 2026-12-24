package com.sentinelbank.access.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.access.change.RoleChangeService;
import com.sentinelbank.access.policy.ApprovalPolicy;
import com.sentinelbank.access.request.AccessRequest;
import com.sentinelbank.access.request.AccessRequestService;
import com.sentinelbank.access.review.AccessReview;
import com.sentinelbank.access.review.AccessReview.Decision;
import com.sentinelbank.access.review.AccessReviewService;
import com.sentinelbank.common.web.CurrentUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/access")
public class AccessController {

    private static final String REQUESTABLE = "TELLER|LOAN_OFFICER|LOAN_APPROVER|BRANCH_MANAGER|SECURITY_ANALYST|AUDITOR";

    public record NewRequest(
            @NotNull @Pattern(regexp = REQUESTABLE, message = "must be one of the roles in GET /api/access/roles") String role,
            @NotBlank @Size(min = 10, max = 500) String reason) {
    }

    public record ReasonRequest(@NotBlank @Size(min = 10, max = 500) String reason) {
    }

    public record ReviewDecision(@NotNull Decision decision, @NotBlank @Size(min = 10, max = 500) String note) {
    }

    private final AccessRequestService requests;
    private final AccessReviewService reviews;
    private final RoleChangeService roleChanges;

    public AccessController(AccessRequestService requests, AccessReviewService reviews, RoleChangeService roleChanges) {
        this.requests = requests;
        this.reviews = reviews;
        this.roleChanges = roleChanges;
    }

    // ------------------------------------------------------------ requests

    @GetMapping("/roles")
    public List<String> requestableRoles() {
        return ApprovalPolicy.REQUESTABLE_ROLES;
    }

    /** POST /api/access/requests  {"role": "LOAN_APPROVER", "reason": "..."} */
    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public AccessRequest create(@Valid @RequestBody NewRequest request) {
        return requests.create(CurrentUser.employee(), request.role(), request.reason());
    }

    @GetMapping("/requests/mine")
    public List<AccessRequest> mine() {
        return requests.mine(CurrentUser.employee());
    }

    /** What is waiting for MY decision. */
    @GetMapping("/requests/pending")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN')")
    public List<AccessRequest> pending() {
        return requests.waitingFor(CurrentUser.employee());
    }

    @PostMapping("/requests/{id}/approve")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN')")
    public AccessRequest approve(@PathVariable long id) {
        requests.approve(CurrentUser.employee(), id);
        roleChanges.applyPending(); // the decision is saved: now tell Keycloak
        return requests.get(id);
    }

    @PostMapping("/requests/{id}/reject")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN')")
    public AccessRequest reject(@PathVariable long id, @Valid @RequestBody ReasonRequest request) {
        requests.reject(CurrentUser.employee(), id, request.reason());
        return requests.get(id);
    }

    // ------------------------------------------------------------ access reviews

    @GetMapping("/reviews")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN', 'AUDITOR')")
    public List<AccessReview> reviews() {
        return reviews.all();
    }

    /** Starts this quarter's review now instead of waiting for the next morning. */
    @PostMapping("/reviews")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public AccessReview startReview() {
        return reviews.start(CurrentUser.employee().username());
    }

    @GetMapping("/reviews/{id}/items")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN', 'AUDITOR')")
    public List<AccessReview.Item> items(@PathVariable long id) {
        return reviews.items(id, CurrentUser.employee());
    }

    /** POST /api/access/reviews/items/12  {"decision": "REVOKE", "note": "..."} */
    @PostMapping("/reviews/items/{id}")
    @PreAuthorize("hasAnyRole('BRANCH_MANAGER', 'ADMIN')")
    public AccessReview.Item decide(@PathVariable long id, @Valid @RequestBody ReviewDecision request) {
        AccessReview.Item item = reviews.decide(id, CurrentUser.employee(), request.decision(), request.note());
        roleChanges.applyPending();
        return item;
    }
}
