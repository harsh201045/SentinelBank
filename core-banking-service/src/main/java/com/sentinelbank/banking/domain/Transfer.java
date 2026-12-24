package com.sentinelbank.banking.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public ID shown to users. The internal numeric ID is never exposed (no guessing "id=1, 2, 3..."). */
    @Column(nullable = false, unique = true, updatable = false)
    private String reference;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "initiated_by", nullable = false, updatable = false)
    private String initiatedBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_account_id", nullable = false, updatable = false)
    private Account fromAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_account_id", nullable = false, updatable = false)
    private Account toAccount;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransferStatus status;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Transfer() {
        // for JPA
    }

    public Transfer(String idempotencyKey, String initiatedBy, Account fromAccount, Account toAccount,
                    BigDecimal amount, String note, TransferStatus status) {
        this.reference = "TRF-" + UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.initiatedBy = initiatedBy;
        this.fromAccount = fromAccount;
        this.toAccount = toAccount;
        this.amount = amount;
        this.note = note;
        this.status = status;
    }

    public void markCompleted() {
        this.status = TransferStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    public void markReviewed(String reviewer, TransferStatus outcome) {
        this.reviewedBy = reviewer;
        this.reviewedAt = Instant.now();
        this.status = outcome;
        if (outcome == TransferStatus.COMPLETED) {
            this.completedAt = this.reviewedAt;
        }
    }

    /** True if a retried request asks for exactly the same transfer. */
    public boolean sameRequestAs(String fromAccountNumber, String toAccountNumber, BigDecimal requestedAmount) {
        return fromAccount.getAccountNumber().equals(fromAccountNumber)
                && toAccount.getAccountNumber().equals(toAccountNumber)
                && amount.compareTo(requestedAmount) == 0;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getInitiatedBy() { return initiatedBy; }
    public Account getFromAccount() { return fromAccount; }
    public Account getToAccount() { return toAccount; }
    public BigDecimal getAmount() { return amount; }
    public String getNote() { return note; }
    public TransferStatus getStatus() { return status; }
    public String getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
}
