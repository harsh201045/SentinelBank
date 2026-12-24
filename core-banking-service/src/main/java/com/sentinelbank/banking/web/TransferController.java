package com.sentinelbank.banking.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.banking.security.CurrentEmployeeProvider;
import com.sentinelbank.banking.service.TransferService;
import com.sentinelbank.banking.web.dto.CustomerDtos.ReasonRequest;
import com.sentinelbank.banking.web.dto.TransferDtos.TransferRequest;
import com.sentinelbank.banking.web.dto.TransferDtos.TransferView;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

@RestController
@RequestMapping("/api/banking/transfers")
public class TransferController {

    private static final String REFERENCE = "^TRF-[0-9a-f-]{36}$";

    private final TransferService transferService;
    private final CurrentEmployeeProvider currentEmployee;

    public TransferController(TransferService transferService, CurrentEmployeeProvider currentEmployee) {
        this.transferService = transferService;
        this.currentEmployee = currentEmployee;
    }

    /**
     * POST /api/banking/transfers
     * Header "Idempotency-Key: <unique id per transfer>" is required: retrying with the same key is safe.
     * 201 = new transfer, 200 = replay of an earlier request (nothing executed again).
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('TELLER', 'BRANCH_MANAGER')")
    public ResponseEntity<TransferView> create(
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "^[A-Za-z0-9-]{8,80}$") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransferView view = transferService.create(currentEmployee.get(), request, idempotencyKey);
        return ResponseEntity.status(view.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(view);
    }

    @GetMapping("/{reference}")
    @PreAuthorize("hasAnyRole('TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER')")
    public TransferView get(@PathVariable @Pattern(regexp = REFERENCE) String reference) {
        return transferService.get(currentEmployee.get(), reference);
    }

    /** Transfers in my branches waiting for a second approver. */
    @GetMapping("/pending")
    @PreAuthorize("hasRole('BRANCH_MANAGER')")
    public List<TransferView> pending() {
        return transferService.pendingForReview(currentEmployee.get());
    }

    @PostMapping("/{reference}/approve")
    @PreAuthorize("hasRole('BRANCH_MANAGER')")
    public TransferView approve(@PathVariable @Pattern(regexp = REFERENCE) String reference) {
        return transferService.approve(currentEmployee.get(), reference);
    }

    @PostMapping("/{reference}/reject")
    @PreAuthorize("hasRole('BRANCH_MANAGER')")
    public TransferView reject(@PathVariable @Pattern(regexp = REFERENCE) String reference,
                               @Valid @RequestBody ReasonRequest request) {
        return transferService.reject(currentEmployee.get(), reference, request.reason());
    }
}
