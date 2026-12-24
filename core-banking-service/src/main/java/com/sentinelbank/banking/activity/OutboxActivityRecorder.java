package com.sentinelbank.banking.activity;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.sentinelbank.common.event.KafkaTopics;
import com.sentinelbank.common.event.UserActivityEvent;
import com.sentinelbank.common.messaging.Outbox;

/**
 * Saves every activity event in the outbox table. OutboxPublisher then sends it to Kafka.
 *
 * Why not send to Kafka directly: the database and Kafka can't share a transaction.
 * If Kafka were down, or the app crashed at the wrong moment, money could move
 * without an audit event. With the outbox, both are saved together or not at all.
 *
 * It also fails closed: if the event can't be saved, the employee doesn't get the data.
 */
@Component
public class OutboxActivityRecorder implements ActivityRecorder {

    private static final String SOURCE = "core-banking-service";

    private final Outbox outbox;
    private final LoggingActivityRecorder activityLog;
    private final TransactionTemplate sameTransaction;
    private final TransactionTemplate ownTransaction;

    public OutboxActivityRecorder(Outbox outbox, LoggingActivityRecorder activityLog,
                                  PlatformTransactionManager transactionManager) {
        this.outbox = outbox;
        this.activityLog = activityLog;
        this.sameTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void record(ActivityEvent e) {
        // A denied action ends in an exception, which rolls the caller's transaction back.
        // Its event needs its own transaction, or the evidence would be rolled back too.
        TransactionTemplate transaction = e.outcome() == ActivityEvent.Outcome.DENIED ? ownTransaction : sameTransaction;
        transaction.executeWithoutResult(status ->
                outbox.save(KafkaTopics.USER_ACTIVITY, e.actor(), toMessage(e)));
        activityLog.record(e);
    }

    private static UserActivityEvent toMessage(ActivityEvent e) {
        return new UserActivityEvent(UUID.randomUUID(), SOURCE, e.timestamp(), e.correlationId(), e.clientIp(),
                e.actor(), e.action().name(), e.resourceType(), e.resourceId(), e.branch(), e.outcome().name(),
                e.details() != null ? e.details() : Map.of());
    }
}
