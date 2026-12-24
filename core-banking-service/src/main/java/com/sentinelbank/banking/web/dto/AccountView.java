package com.sentinelbank.banking.web.dto;

import java.math.BigDecimal;

import com.sentinelbank.banking.domain.Account;

public record AccountView(String accountNumber, String type, String status, BigDecimal balance, String branch,
                          String customerNumber, String customerName) {

    public static AccountView of(Account a) {
        return new AccountView(a.getAccountNumber(), a.getType().name(), a.getStatus().name(), a.getBalance(),
                a.getBranch(), a.getCustomer().getCustomerNumber(), a.getCustomer().getFullName());
    }
}
