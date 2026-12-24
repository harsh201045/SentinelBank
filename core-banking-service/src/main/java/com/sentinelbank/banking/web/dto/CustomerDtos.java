package com.sentinelbank.banking.web.dto;

import java.math.BigDecimal;
import java.util.List;

import com.sentinelbank.banking.crypto.Masking;
import com.sentinelbank.banking.domain.Account;
import com.sentinelbank.banking.domain.Customer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * What the API returns about customers.
 * Entities are never returned directly: these records decide exactly which
 * fields leave the service, and PII is always masked unless explicitly revealed.
 */
public final class CustomerDtos {

    private CustomerDtos() {
    }

    /** One row in a customer list. */
    public record CustomerSummary(String customerNumber, String fullName, String branch, boolean vip, String pan) {
        public static CustomerSummary of(Customer c) {
            return new CustomerSummary(c.getCustomerNumber(), c.getFullName(), c.getBranch(), c.isVip(),
                    Masking.pan(c.getPan()));
        }
    }

    /** Full customer view, still masked. */
    public record CustomerDetail(String customerNumber, String fullName, String email, String aadhaar, String pan,
                                 String phone, String branch, boolean vip, List<AccountSummary> accounts) {
        public static CustomerDetail of(Customer c, List<Account> accounts) {
            return new CustomerDetail(c.getCustomerNumber(), c.getFullName(), Masking.email(c.getEmail()),
                    Masking.aadhaar(c.getAadhaar()), Masking.pan(c.getPan()), Masking.phone(c.getPhone()),
                    c.getBranch(), c.isVip(), accounts.stream().map(AccountSummary::of).toList());
        }
    }

    public record AccountSummary(String accountNumber, String type, String status, BigDecimal balance) {
        public static AccountSummary of(Account a) {
            return new AccountSummary(a.getAccountNumber(), a.getType().name(), a.getStatus().name(), a.getBalance());
        }
    }

    /** Unmasked PII. Only returned by the "reveal" endpoint, to managers, with a recorded reason. */
    public record CustomerPii(String customerNumber, String fullName, String email, String aadhaar, String pan,
                              String phone, String accessReason) {
        public static CustomerPii of(Customer c, String reason) {
            return new CustomerPii(c.getCustomerNumber(), c.getFullName(), c.getEmail(), c.getAadhaar(),
                    c.getPan(), c.getPhone(), reason);
        }
    }

    /** "Why do you need to see this?" A justification is required for every sensitive action. */
    public record ReasonRequest(
            @NotBlank @Size(min = 10, max = 300, message = "must be between 10 and 300 characters") String reason) {
    }
}
