package com.sentinelbank.audit.chain;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.audit.chain.AuditEntryRepository.ChainHead;

/**
 * Recalculates every hash from the first entry to the last, and reports the first place where something is wrong.
 *
 * One attack a chain alone can't show: deleting the NEWEST entries and moving the
 * head back. What remains is a shorter, perfectly valid chain. The defense is a
 * "checkpoint": the auditor notes headSequence and headHash of each verification
 * somewhere outside this system, and passes them in the next time.
 */
@Service
public class ChainVerifier {

    private static final Logger log = LoggerFactory.getLogger(ChainVerifier.class);
    private static final int BATCH_SIZE = 1000;

    public enum Problem {
        /** The entry's data doesn't match its hash: it was edited. */
        ENTRY_MODIFIED,
        /** A sequence number is missing: an entry was deleted. */
        ENTRY_MISSING,
        /** The entry doesn't continue from the one before it. */
        CHAIN_BROKEN,
        /** The recorded end of the chain doesn't match the last entry: entries were removed or added at the end. */
        HEAD_MISMATCH,
        /** The entry from the auditor's earlier checkpoint is gone or different. */
        CHECKPOINT_MISMATCH
    }

    public record Checkpoint(long sequence, String hash) {
    }

    /** problem and brokenAtSequence are null when the chain is valid. */
    public record ChainReport(boolean valid, long entriesChecked, Problem problem, Long brokenAtSequence,
                              long headSequence, String headHash, Instant verifiedAt) {
    }

    private final AuditEntryRepository entries;
    private final ChainHasher hasher;

    public ChainVerifier(AuditEntryRepository entries, ChainHasher hasher) {
        this.entries = entries;
        this.hasher = hasher;
    }

    /**
     * REPEATABLE READ: the whole check sees the log as it was at one moment, so events
     * arriving meanwhile don't look like tampering. Appends are not blocked.
     *
     * @param checkpoint an earlier headSequence and headHash, or null
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ChainReport verify(Checkpoint checkpoint) {
        ChainHead head = entries.head();
        long last = 0;
        String previousHash = ChainHasher.GENESIS_HASH;

        List<AuditEntry> batch;
        do {
            batch = entries.findAfter(last, BATCH_SIZE);
            for (AuditEntry entry : batch) {
                Problem problem = check(entry, last + 1, previousHash, checkpoint);
                if (problem != null) {
                    long brokenAt = problem == Problem.ENTRY_MISSING ? last + 1 : entry.sequence();
                    return broken(problem, brokenAt, last, head);
                }
                last = entry.sequence();
                previousHash = entry.hash();
            }
        } while (batch.size() == BATCH_SIZE);

        if (head.sequence() != last || !head.hash().equals(previousHash)) {
            return broken(Problem.HEAD_MISMATCH, Math.min(head.sequence(), last) + 1, last, head);
        }
        if (checkpoint != null && checkpoint.sequence() > last) {
            return broken(Problem.CHECKPOINT_MISMATCH, last + 1, last, head);
        }
        return new ChainReport(true, last, null, null, head.sequence(), head.hash(), Instant.now());
    }

    private Problem check(AuditEntry entry, long expectedSequence, String previousHash, Checkpoint checkpoint) {
        if (entry.sequence() != expectedSequence) {
            return Problem.ENTRY_MISSING;
        }
        if (!entry.hash().equals(hasher.hash(entry))) {
            return Problem.ENTRY_MODIFIED;
        }
        if (!entry.previousHash().equals(previousHash)) {
            return Problem.CHAIN_BROKEN;
        }
        if (checkpoint != null && checkpoint.sequence() == entry.sequence()
                && !checkpoint.hash().equals(entry.hash())) {
            return Problem.CHECKPOINT_MISMATCH;
        }
        return null;
    }

    private static ChainReport broken(Problem problem, long sequence, long checked, ChainHead head) {
        log.error("AUDIT LOG TAMPERING DETECTED: {} at entry {}", problem, sequence);
        return new ChainReport(false, checked, problem, sequence, head.sequence(), head.hash(), Instant.now());
    }
}
