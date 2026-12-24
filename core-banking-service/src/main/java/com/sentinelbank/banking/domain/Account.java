package com.sentinelbank.banking.domain;

import java.math.BigDecimal;
import java.time.Instant;

import com.sentinelbank.banking.service.BankingExceptions.BusinessRuleException;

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
import jakarta.persistence.Version;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, unique = true, updatable = false)
    private String accountNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    private Customer customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(nullable = false)
    private String branch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    /** Optimistic locking: a second safety net against two updates overwriting each other. */
    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Account() {
        // for JPA
    }

    public Account(String accountNumber, Customer customer, AccountType type, BigDecimal openingBalance) {
        this.accountNumber = accountNumber;
        this.customer = customer;
        this.type = type;
        this.balance = openingBalance;
        this.branch = customer.getBranch();
        this.status = AccountStatus.ACTIVE;
    }

    public void debit(BigDecimal amount) {
        requireActive();
        if (balance.compareTo(amount) < 0) {
            throw new BusinessRuleException("Insufficient funds in account " + accountNumber);
        }
        balance = balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        requireActive();
        balance = balance.add(amount);
    }

    public void requireActive() {
        if (status != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Account " + accountNumber + " is " + status);
        }
    }

    public Long getId() { return id; }
    public String getAccountNumber() { return accountNumber; }
    public Customer getCustomer() { return customer; }
    public AccountType getType() { return type; }
    public BigDecimal getBalance() { return balance; }
    public String getBranch() { return branch; }
    public AccountStatus getStatus() { return status; }

    @Override
    public String toString() {
        return "Account[" + accountNumber + ", branch=" + branch + "]";
    }
}
