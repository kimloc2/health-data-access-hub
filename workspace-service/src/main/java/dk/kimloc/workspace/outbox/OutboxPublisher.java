package dk.kimloc.workspace.outbox;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import dk.kimloc.workspace.messaging.KafkaConfig;

// Sends unpublished WorkspaceReady events from the outbox to Kafka.
// At-least-once: a crash after sending but before marking the row sends it again,
// so consumers of workspace.events must use eventId to ignore duplicates.
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafkaTemplate;
    // Runs a block of code in a database transaction (needed for the row locks below)
    private final TransactionTemplate transactionTemplate;

    public OutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafkaTemplate,
                           TransactionTemplate transactionTemplate) {
        this.jdbc = jdbc;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    // Runs 2 seconds after the previous run has finished
    @Scheduled(fixedDelay = 2000)
    public void publishPendingEvents() {
        transactionTemplate.executeWithoutResult(status -> publishBatch());
    }

    // Publishes up to 50 events, oldest first.
    // FOR UPDATE SKIP LOCKED: a second replica would skip rows this one is sending.
    private void publishBatch() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, aggregate_id, payload::text AS payload FROM outbox_event "
                        + "WHERE published_at IS NULL ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED");

        for (Map<String, Object> row : rows) {
            // Read the columns of this row
            UUID eventId = (UUID) row.get("id");
            String messageKey = row.get("aggregate_id").toString();
            String payload = (String) row.get("payload");

            try {
                // Send and wait max 10 s for Kafka to confirm (acks=all); key = applicationId keeps order
                kafkaTemplate.send(KafkaConfig.WORKSPACE_EVENTS_TOPIC, messageKey, payload).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                // The application is shutting down: keep the interrupt flag and stop
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException exception) {
                // Kafka not reachable: stop here; this row stays unpublished and is retried next run
                log.warn("Kafka unavailable, outbox event {} will be retried: {}", eventId, exception.getMessage());
                return;
            }

            // Kafka confirmed: mark the row as published
            jdbc.update("UPDATE outbox_event SET published_at = ? WHERE id = ?",
                    OffsetDateTime.now(ZoneOffset.UTC), eventId);
            log.info("Published WorkspaceReady eventId={} applicationId={}", eventId, messageKey);
        }
    }
}
