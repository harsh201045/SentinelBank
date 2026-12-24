package com.sentinelbank.banking.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.banking.security.CurrentEmployeeProvider;
import com.sentinelbank.banking.service.AccountService;
import com.sentinelbank.banking.web.dto.AccountView;

import jakarta.validation.constraints.Pattern;

@RestController
@RequestMapping("/api/banking/accounts")
@PreAuthorize("hasAnyRole('TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER')")
public class AccountController {

    private final AccountService accountService;
    private final CurrentEmployeeProvider currentEmployee;

    public AccountController(AccountService accountService, CurrentEmployeeProvider currentEmployee) {
        this.accountService = accountService;
        this.currentEmployee = currentEmployee;
    }

    /** GET /api/banking/accounts/SB10010001 */
    @GetMapping("/{accountNumber}")
    public AccountView get(@PathVariable @Pattern(regexp = "^SB\\d{8}$") String accountNumber) {
        return accountService.get(currentEmployee.get(), accountNumber);
    }
}
