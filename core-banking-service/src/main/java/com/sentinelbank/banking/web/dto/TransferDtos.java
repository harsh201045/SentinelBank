package com.sentinelbank.banking.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.sentinelbank.banking.domain.Transfer;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class TransferDtos {

    private TransferDtos() {
    }

    public record TransferRequest(
            @NotBlank @Pattern(regexp = "^SB\\d{8}$", message = "must be a valid account number") String fromAccount,
            @NotBlank @Pattern(regexp = "^SB\\d{8}$", message = "must be a valid account number") String toAccount,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
            @Size(max = 140) String note) {
    }

    /**
     * @param replayed true if this response is for a retried request (same Idempotency-Key):
     *                 the transfer was NOT executed again.
     */
    public record TransferView(String reference, String fromAccount, String toAccount, BigDecimal amount,
                               String status, String initiatedBy, String reviewedBy, String note,
                               Instant createdAt, Instant completedAt, boolean replayed) {

        public static TransferView of(Transfer t, boolean replayed) {
            return new TransferView(t.getReference(), t.getFromAccount().getAccountNumber(),
                    t.getToAccount().getAccountNumber(), t.getAmount(), t.getStatus().name(), t.getInitiatedBy(),
                    t.getReviewedBy(), t.getNote(), t.getCreatedAt(), t.getCompletedAt(), replayed);
        }
    }
}
