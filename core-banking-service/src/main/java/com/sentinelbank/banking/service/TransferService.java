package com.sentinelbank.banking.service;

import static com.sentinelbank.banking.activity.ActivityAction.SEPARATION_OF_DUTIES_VIOLATION;
import static com.sentinelbank.banking.activity.ActivityAction.TRANSFER_APPROVED;
import static com.sentinelbank.banking.activity.ActivityAction.TRANSFER_COMPLETED;
import static com.sentinelbank.banking.activity.ActivityAction.TRANSFER_PENDING_APPROVAL;
import static com.sentinelbank.banking.activity.ActivityAction.TRANSFER_REJECTED;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.banking.activity.ActivityRecorder;
import com.sentinelbank.banking.domain.Account;
import com.sentinelbank.banking.domain.Transfer;
import com.sentinelbank.banking.domain.TransferStatus;
import com.sentinelbank.banking.repository.AccountRepository;
import com.sentinelbank.banking.repository.TransferRepository;
import com.sentinelbank.banking.security.BranchAccessPolicy;
import com.sentinelbank.banking.security.CurrentEmployee;
import com.sentinelbank.banking.service.BankingExceptions.BusinessRuleException;
import com.sentinelbank.banking.service.BankingExceptions.ConflictException;
import com.sentinelbank.banking.service.BankingExceptions.NotFoundException;
import com.sentinelbank.banking.service.BankingExceptions.SeparationOfDutiesException;
import com.sentinelbank.banking.web.dto.TransferDtos.TransferRequest;
import com.sentinelbank.banking.web.dto.TransferDtos.TransferView;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/**
 * Money movement, with the three protections banks care about most:
 *
 * 1. Idempotency: a retried request (network timeout, double click) never moves money twice.
 * 2. Maker-checker: big transfers need a SECOND person to approve. Nobody approves their own.
 * 3. Row locking: two transfers touching the same account can't corrupt its balance.
 */
@Service
public class TransferService {

    private final TransferRepository transfers;
    private final AccountRepository accounts;
    private final BranchAccessPolicy branchPolicy;
    private final ActivityRecorder recorder;
    private final EntityManager entityManager;
    private final BigDecimal approvalThreshold;

    public TransferService(TransferRepository transfers, AccountRepository accounts, BranchAccessPolicy branchPolicy,
                           ActivityRecorder recorder, EntityManager entityManager,
                           @Value("${sentinelbank.transfers.approval-threshold}") BigDecimal approvalThreshold) {
        this.transfers = transfers;
        this.accounts = accounts;
        this.branchPolicy = branchPolicy;
        this.recorder = recorder;
        this.entityManager = entityManager;
        this.approvalThreshold = approvalThreshold;
    }

    @Transactional
    public TransferView create(CurrentEmployee employee, TransferRequest request, String idempotencyKey) {
        // 1. Seen this key before? Return the original result instead of doing it again.
        var previous = transfers.findByInitiatedByAndIdempotencyKey(employee.username(), idempotencyKey);
        if (previous.isPresent()) {
            Transfer original = previous.get();
            if (!original.sameRequestAs(request.fromAccount(), request.toAccount(), request.amount())) {
                throw new ConflictException("This Idempotency-Key was already used for a different transfer");
            }
            return TransferView.of(original, true);
        }

        if (request.fromAccount().equals(request.toAccount())) {
            throw new BusinessRuleException("Cannot transfer to the same account");
        }
        Account from = findAccount(request.fromAccount());
        Account to = findAccount(request.toAccount());

        // ABAC: you can only send money FROM an account of your own branch
        branchPolicy.requireAccess(employee, from.getBranch());
        from.requireActive();
        to.requireActive();
        if (from.getBalance().compareTo(request.amount()) < 0) {
            throw new BusinessRuleException("Insufficient funds in account " + from.getAccountNumber());
        }

        boolean needsApproval = request.amount().compareTo(approvalThreshold) > 0;
        Transfer transfer = new Transfer(idempotencyKey, employee.username(), from, to, request.amount(),
                request.note(), TransferStatus.PENDING_APPROVAL);

        // Save first: the unique (initiated_by, idempotency_key) constraint "reserves" the key.
        // If the same request arrives twice at the same instant, the second insert fails here.
        try {
            transfers.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("A transfer with this Idempotency-Key is already being processed");
        }

        if (needsApproval) {
            recorder.success(employee, TRANSFER_PENDING_APPROVAL, "transfer", transfer.getReference(),
                    from.getBranch(), details(transfer));
        } else {
            moveMoney(transfer);
            transfer.markCompleted();
            recorder.success(employee, TRANSFER_COMPLETED, "transfer", transfer.getReference(),
                    from.getBranch(), details(transfer));
        }
        return TransferView.of(transfer, false);
    }

    @Transactional
    public TransferView approve(CurrentEmployee manager, String reference) {
        Transfer transfer = findForReview(manager, reference);

        // Maker-checker (four-eyes principle): the person who created it can never approve it
        if (transfer.getInitiatedBy().equals(manager.username())) {
            recorder.denied(manager.username(), SEPARATION_OF_DUTIES_VIOLATION, "transfer", reference,
                    transfer.getFromAccount().getBranch(), details(transfer));
            throw new SeparationOfDutiesException("You cannot approve a transfer you initiated (maker-checker rule)");
        }

        moveMoney(transfer);
        transfer.markReviewed(manager.username(), TransferStatus.COMPLETED);
        recorder.success(manager, TRANSFER_APPROVED, "transfer", reference,
                transfer.getFromAccount().getBranch(), details(transfer));
        return TransferView.of(transfer, false);
    }

    @Transactional
    public TransferView reject(CurrentEmployee manager, String reference, String reason) {
        Transfer transfer = findForReview(manager, reference);
        transfer.markReviewed(manager.username(), TransferStatus.REJECTED);

        Map<String, Object> details = new java.util.HashMap<>(details(transfer));
        details.put("reason", reason);
        recorder.success(manager, TRANSFER_REJECTED, "transfer", reference,
                transfer.getFromAccount().getBranch(), details);
        return TransferView.of(transfer, false);
    }

    @Transactional(readOnly = true)
    public TransferView get(CurrentEmployee employee, String reference) {
        Transfer transfer = transfers.findByReference(reference)
                .orElseThrow(() -> new NotFoundException("Transfer " + reference + " not found"));
        branchPolicy.requireAccess(employee, transfer.getFromAccount().getBranch());
        return TransferView.of(transfer, false);
    }

    @Transactional(readOnly = true)
    public List<TransferView> pendingForReview(CurrentEmployee manager) {
        if (manager.branches().isEmpty()) {
            return List.of();
        }
        return transfers.findByStatusAndFromAccount_BranchInOrderByCreatedAtAsc(
                        TransferStatus.PENDING_APPROVAL, manager.branches())
                .stream().map(t -> TransferView.of(t, false)).toList();
    }

    /** Loads a pending transfer with a row lock, after checking the reviewer's branch. */
    private Transfer findForReview(CurrentEmployee manager, String reference) {
        Transfer transfer = transfers.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new NotFoundException("Transfer " + reference + " not found"));
        branchPolicy.requireAccess(manager, transfer.getFromAccount().getBranch());
        if (transfer.getStatus() != TransferStatus.PENDING_APPROVAL) {
            throw new ConflictException("Transfer is already " + transfer.getStatus());
        }
        return transfer;
    }

    /**
     * Locks both accounts (SELECT ... FOR UPDATE), re-reading their balances after
     * the lock is taken, then moves the money.
     *
     * Locks are always taken in ID order: if transfer A->B and transfer B->A ran at
     * once and each locked "its" first account, they would wait for each other forever
     * (a deadlock). A fixed order makes that impossible.
     *
     * Why refresh (and not a plain locking query): an account loaded earlier in this
     * transaction would keep its old in-memory balance. Refresh re-reads it from the DB.
     */
    private void moveMoney(Transfer transfer) {
        Stream.of(transfer.getFromAccount(), transfer.getToAccount())
                .sorted(Comparator.comparing(Account::getId))
                .forEach(account -> entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE));

        transfer.getFromAccount().debit(transfer.getAmount());
        transfer.getToAccount().credit(transfer.getAmount());
    }

    private Account findAccount(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException("Account " + accountNumber + " not found"));
    }

    private static Map<String, Object> details(Transfer t) {
        return Map.of(
                "amount", t.getAmount(),
                "fromAccount", t.getFromAccount().getAccountNumber(),
                "toAccount", t.getToAccount().getAccountNumber(),
                "toBranch", t.getToAccount().getBranch(),
                "initiatedBy", t.getInitiatedBy());
    }
}
