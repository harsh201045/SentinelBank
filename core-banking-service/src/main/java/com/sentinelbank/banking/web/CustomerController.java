package com.sentinelbank.banking.web;

import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.banking.security.CurrentEmployeeProvider;
import com.sentinelbank.banking.service.CustomerService;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerDetail;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerPii;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerSummary;
import com.sentinelbank.banking.web.dto.CustomerDtos.ReasonRequest;
import com.sentinelbank.banking.web.dto.PageResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

@RestController
@RequestMapping("/api/banking/customers")
@PreAuthorize("hasAnyRole('TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER')")
public class CustomerController {

    private static final String CUSTOMER_NUMBER = "^C\\d{4,10}$";

    private final CustomerService customerService;
    private final CurrentEmployeeProvider currentEmployee;

    public CustomerController(CustomerService customerService, CurrentEmployeeProvider currentEmployee) {
        this.customerService = customerService;
        this.currentEmployee = currentEmployee;
    }

    /** GET /api/banking/customers?page=0&size=20 : own branch only, masked, max 50 per page */
    @GetMapping
    public PageResponse<CustomerSummary> list(Pageable pageable) {
        return customerService.list(currentEmployee.get(), pageable);
    }

    /** GET /api/banking/customers/C1001 */
    @GetMapping("/{customerNumber}")
    public CustomerDetail get(@PathVariable @Pattern(regexp = CUSTOMER_NUMBER) String customerNumber) {
        return customerService.get(currentEmployee.get(), customerNumber);
    }

    /** GET /api/banking/customers/search?pan=ABCDE1234F */
    @GetMapping("/search")
    public CustomerDetail searchByPan(@RequestParam String pan) {
        return customerService.searchByPan(currentEmployee.get(), pan);
    }

    /** POST /api/banking/customers/C1001/pii-access  {"reason": "..."} : managers only, reason required */
    @PostMapping("/{customerNumber}/pii-access")
    @PreAuthorize("hasRole('BRANCH_MANAGER')")
    public CustomerPii revealPii(@PathVariable @Pattern(regexp = CUSTOMER_NUMBER) String customerNumber,
                                 @Valid @RequestBody ReasonRequest request) {
        return customerService.revealPii(currentEmployee.get(), customerNumber, request.reason());
    }
}
