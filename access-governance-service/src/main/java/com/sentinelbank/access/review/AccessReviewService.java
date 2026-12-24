package com.sentinelbank.access.review;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.sentinelbank.access.change.RoleChangeRepository;
import com.sentinelbank.access.config.AccessEventPublisher;
import com.sentinelbank.common.keycloak.KeycloakClient;
import com.sentinelbank.access.policy.ApprovalPolicy;
import com.sentinelbank.access.policy.GovernanceExceptions.ConflictException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotFoundException;
import com.sentinelbank.access.policy.GovernanceExceptions.NotYourDecisionException;
import com.sentinelbank.common.security.SeparationOfDuties;
import com.sentinelbank.access.review.AccessReview.Decision;
import com.sentinelbank.access.review.AccessReview.Item;
import com.sentinelbank.common.security.Roles;
import com.sentinelbank.common.web.Employee;

/**
 * Quarterly access review: someone looks at every role of every employee and
 * confirms it or takes it away. This catches access nobody needs anymore, for
 * example after a move to another department.
 */
@Service
public class AccessReviewService {

    private static final Logger log = LoggerFactory.getLogger(AccessReviewService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final AccessReviewRepository reviews;
    private final RoleChangeRepository changes;
    private final KeycloakClient keycloak;
    private final AccessEventPublisher events;
    private final TransactionTemplate transaction;
    private final Duration reviewTime;

    AccessReviewService(AccessReviewRepository reviews, RoleChangeRepository changes, KeycloakClient keycloak,
                        AccessEventPublisher events, PlatformTransactionManager transactionManager,
                        @Value("${sentinelbank.governance.review-days}") int reviewDays) {
        this.reviews = reviews;
        this.changes = changes;
        this.keycloak = keycloak;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
        this.reviewTime = Duration.ofDays(reviewDays);
    }

    /** Runs daily, not once per quarter: if the service or Keycloak is down on the first day, it starts on the next. */
    @Scheduled(cron = "${sentinelbank.governance.review-cron}", zone = "Asia/Kolkata")
    void startIfMissing() {
        if (!reviews.exists(currentQuarter())) {
            log.info("Starting access review {}", start(AccessEventPublisher.SYSTEM).name());
        }
    }

    /** Takes a snapshot of who has which role right now. */
    public AccessReview start(String startedBy) {
        String name = currentQuarter();
        Map<String, Set<String>> rolesByEmployee = new TreeMap<>();
        for (String role : Roles.WITH_ACCESS) {
            keycloak.employeesWithRole(role).forEach(account ->
                    rolesByEmployee.computeIfAbsent(account.username(), e -> new TreeSet<>()).add(role));
        }
        Map<String, Set<String>> branches = keycloak.branchesByEmployee();

        Long id = transaction.execute(tx -> {
            Instant now = Instant.now();
            long reviewId = reviews.insert(name, startedBy, now, now.plus(reviewTime))
                    .orElseThrow(() -> new ConflictException("Access review " + name + " already exists"));
            rolesByEmployee.forEach((employee, roles) -> roles.forEach(role ->
                    reviews.insertItem(reviewId, employee, role, branches.getOrDefault(employee, Set.of()),
                            SeparationOfDuties.conflicts(role, roles))));
            events.success(startedBy, "ACCESS_REVIEW_STARTED", "access review", name,
                    Map.of("employees", rolesByEmployee.size()));
            return reviewId;
        });
        return reviews.find(id).orElseThrow();
    }

    public List<AccessReview> all() {
        return reviews.all();
    }

    /** Admins and auditors see the whole review, managers only what they may decide. */
    public List<Item> items(long reviewId, Employee viewer) {
        reviews.find(reviewId).orElseThrow(NotFoundException::new);
        boolean seesAll = viewer.hasRole(Roles.ADMIN) || viewer.hasRole(Roles.AUDITOR);
        return reviews.items(reviewId).stream().filter(item -> seesAll || mayDecide(viewer, item)).toList();
    }

    @Transactional(noRollbackFor = NotYourDecisionException.class)
    public Item decide(long itemId, Employee decider, Decision decision, String note) {
        Item item = reviews.findItem(itemId).orElseThrow(NotFoundException::new);
        if (!mayDecide(decider, item)) {
            events.denied(decider.username(), "review item " + itemId, "NOT_THE_REVIEWER");
            throw new NotYourDecisionException("This review item is not yours to decide");
        }
        changes.lockEmployee(item.employee());
        // Read again: someone may have decided while we waited for the lock
        if (reviews.findItem(itemId).orElseThrow().decision() != null) {
            throw new ConflictException("This item is already decided");
        }
        reviews.decide(itemId, decision, note, decider.username());
        if (decision == Decision.REVOKE) {
            changes.revoke(item.employee(), item.role(), itemId, decider.username());
        }
        events.success(decider.username(), "ACCESS_REVIEWED", "employee", item.employee(),
                Map.of("role", item.role(), "decision", decision.name(), "note", note));
        return reviews.findItem(itemId).orElseThrow();
    }

    private static boolean mayDecide(Employee decider, Item item) {
        return ApprovalPolicy.mayDecide(decider, item.employee(), item.role(), item.branches());
    }

    /** E.g. "2027-Q1", in Indian time. */
    static String currentQuarter() {
        LocalDate today = LocalDate.now(ZONE);
        return today.getYear() + "-Q" + today.get(IsoFields.QUARTER_OF_YEAR);
    }
}
