package com.sentinelbank.banking.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sentinelbank.banking.domain.Transfer;
import com.sentinelbank.banking.domain.TransferStatus;

import jakarta.persistence.LockModeType;

public interface TransferRepository extends JpaRepository<Transfer, Long> {

    Optional<Transfer> findByReference(String reference);

    /**
     * SELECT ... FOR UPDATE on the transfer row. If two managers click "approve"
     * at the same moment, the second waits, then sees it's no longer pending.
     * Without this lock, the money could move twice.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transfer t where t.reference = :reference")
    Optional<Transfer> findByReferenceForUpdate(@Param("reference") String reference);

    Optional<Transfer> findByInitiatedByAndIdempotencyKey(String initiatedBy, String idempotencyKey);

    List<Transfer> findByStatusAndFromAccount_BranchInOrderByCreatedAtAsc(TransferStatus status,
                                                                         Collection<String> branches);
}
