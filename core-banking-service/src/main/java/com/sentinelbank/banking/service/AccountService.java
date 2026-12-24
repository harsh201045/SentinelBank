package com.sentinelbank.banking.service;

import static com.sentinelbank.banking.activity.ActivityAction.VIEW_ACCOUNT;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.banking.activity.ActivityRecorder;
import com.sentinelbank.banking.domain.Account;
import com.sentinelbank.banking.repository.AccountRepository;
import com.sentinelbank.banking.security.BranchAccessPolicy;
import com.sentinelbank.banking.security.CurrentEmployee;
import com.sentinelbank.banking.service.BankingExceptions.NotFoundException;
import com.sentinelbank.banking.web.dto.AccountView;

/** Not read-only transactions: every read also saves its activity event, in the same transaction. */
@Service
@Transactional
public class AccountService {

    private final AccountRepository accounts;
    private final BranchAccessPolicy branchPolicy;
    private final ActivityRecorder recorder;

    public AccountService(AccountRepository accounts, BranchAccessPolicy branchPolicy, ActivityRecorder recorder) {
        this.accounts = accounts;
        this.branchPolicy = branchPolicy;
        this.recorder = recorder;
    }

    public AccountView get(CurrentEmployee employee, String accountNumber) {
        Account account = accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException("Account " + accountNumber + " not found"));
        branchPolicy.requireAccess(employee, account.getBranch());

        recorder.success(employee, VIEW_ACCOUNT, "account", accountNumber, account.getBranch(),
                Map.of("vip", account.getCustomer().isVip()));
        return AccountView.of(account);
    }
}
