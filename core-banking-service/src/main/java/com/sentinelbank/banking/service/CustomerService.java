package com.sentinelbank.banking.service;

import static com.sentinelbank.banking.activity.ActivityAction.LIST_CUSTOMERS;
import static com.sentinelbank.banking.activity.ActivityAction.REVEAL_PII;
import static com.sentinelbank.banking.activity.ActivityAction.SEARCH_CUSTOMER;
import static com.sentinelbank.banking.activity.ActivityAction.VIEW_CUSTOMER;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.banking.activity.ActivityRecorder;
import com.sentinelbank.banking.crypto.BlindIndex;
import com.sentinelbank.banking.domain.Customer;
import com.sentinelbank.banking.repository.AccountRepository;
import com.sentinelbank.banking.repository.CustomerRepository;
import com.sentinelbank.banking.security.BranchAccessPolicy;
import com.sentinelbank.banking.security.CurrentEmployee;
import com.sentinelbank.banking.service.BankingExceptions.NotFoundException;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerDetail;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerPii;
import com.sentinelbank.banking.web.dto.CustomerDtos.CustomerSummary;
import com.sentinelbank.banking.web.dto.PageResponse;

/** Not read-only transactions: every read also saves its activity event, in the same transaction. */
@Service
@Transactional
public class CustomerService {

    private static final Pattern PAN_FORMAT = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");

    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final BlindIndex blindIndex;
    private final BranchAccessPolicy branchPolicy;
    private final ActivityRecorder recorder;

    public CustomerService(CustomerRepository customers, AccountRepository accounts, BlindIndex blindIndex,
                           BranchAccessPolicy branchPolicy, ActivityRecorder recorder) {
        this.customers = customers;
        this.accounts = accounts;
        this.blindIndex = blindIndex;
        this.branchPolicy = branchPolicy;
        this.recorder = recorder;
    }

    /** Customers of the employee's own branches only. The query itself is filtered, not the results. */
    public PageResponse<CustomerSummary> list(CurrentEmployee employee, Pageable requested) {
        // Fixed sort: clients can't sort by arbitrary (possibly encrypted) columns
        Pageable pageable = PageRequest.of(requested.getPageNumber(), requested.getPageSize(),
                Sort.by("customerNumber"));
        Page<Customer> page = employee.branches().isEmpty()
                ? Page.empty(pageable)
                : customers.findByBranchIn(employee.branches(), pageable);

        // recordCount matters: "viewed 50 customers per page, 40 pages in a row" is a bulk-scraping signal
        recorder.success(employee, LIST_CUSTOMERS, "customer", "*", String.join(",", employee.branches()),
                Map.of("recordCount", page.getNumberOfElements(), "page", pageable.getPageNumber()));
        return PageResponse.of(page, CustomerSummary::of);
    }

    public CustomerDetail get(CurrentEmployee employee, String customerNumber) {
        Customer customer = findCustomer(customerNumber);
        branchPolicy.requireAccess(employee, customer.getBranch());

        // VIP flag recorded: unusual interest in VIP customers is a classic insider-threat pattern
        recorder.success(employee, VIEW_CUSTOMER, "customer", customerNumber, customer.getBranch(),
                Map.of("vip", customer.isVip()));
        return CustomerDetail.of(customer, accounts.findByCustomerIdOrderByAccountNumber(customer.getId()));
    }

    /** Find a customer by PAN, using the blind index (HMAC). The PAN is never sent to the database. */
    public CustomerDetail searchByPan(CurrentEmployee employee, String pan) {
        String normalized = pan == null ? "" : pan.trim().toUpperCase(Locale.ROOT);
        if (!PAN_FORMAT.matcher(normalized).matches()) {
            throw new IllegalArgumentException("PAN must look like ABCDE1234F");
        }
        Customer customer = customers.findByPanHash(blindIndex.of(normalized))
                .orElseThrow(() -> new NotFoundException("No customer with this PAN"));
        branchPolicy.requireAccess(employee, customer.getBranch());

        recorder.success(employee, SEARCH_CUSTOMER, "customer", customer.getCustomerNumber(), customer.getBranch(),
                Map.of("searchBy", "PAN", "vip", customer.isVip()));
        return CustomerDetail.of(customer, accounts.findByCustomerIdOrderByAccountNumber(customer.getId()));
    }

    /**
     * "Break-glass" access to unmasked PII. Managers only (checked in the controller),
     * own branch only, and the reason is recorded, so auditors can later ask
     * "why did you look at this customer's Aadhaar?"
     */
    public CustomerPii revealPii(CurrentEmployee employee, String customerNumber, String reason) {
        Customer customer = findCustomer(customerNumber);
        branchPolicy.requireAccess(employee, customer.getBranch());

        recorder.success(employee, REVEAL_PII, "customer", customerNumber, customer.getBranch(),
                Map.of("reason", reason, "vip", customer.isVip(), "fields", List.of("aadhaar", "pan", "phone", "email")));
        return CustomerPii.of(customer, reason);
    }

    private Customer findCustomer(String customerNumber) {
        return customers.findByCustomerNumber(customerNumber)
                .orElseThrow(() -> new NotFoundException("Customer " + customerNumber + " not found"));
    }
}
