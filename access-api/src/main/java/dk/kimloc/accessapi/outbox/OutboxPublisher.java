package dk.kimloc.accessapi.outbox;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.springframework.kafka.KafkaException;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Reads unpublished events from the outbox table and sends them to Kafka.
// Delivery is "at least once": if the app crashes after sending but before
// marking the row, the event is sent again, so consumers must handle duplicates.
@Component
public class OutboxPublisher {

    // Logger for this class
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    // Database access
    private final JdbcTemplate jdbc;

    // Spring's Kafka producer (key and value are plain strings)
    private final KafkaTemplate<String, String> kafkaTemplate;

    // Constructor injection
    public OutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafkaTemplate) {
        this.jdbc = jdbc;
        this.kafkaTemplate = kafkaTemplate;
    }

    // Runs 2 seconds after the previous run has finished
    @Scheduled(fixedDelay = 2000)
    public void publishPendingEvents() {

        // Oldest unpublished events first, max 50 per run
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, aggregate_id, payload::text AS payload FROM outbox_event "
                        + "WHERE published_at IS NULL ORDER BY created_at, id LIMIT 50");

        for (Map<String, Object> row : rows) {

            // Read the columns of this row
            UUID eventId = (UUID) row.get("id");
            String messageKey = row.get("aggregate_id").toString();
            String payload = (String) row.get("payload");

            try {
                // Send and wait max 10 s for Kafka to confirm (acks=all)
                // Same key = same partition = events for one application stay in order
                kafkaTemplate.send(KafkaTopicConfig.ACCESS_EVENTS_TOPIC, messageKey, payload)
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                // The app is shutting down: keep the interrupt flag and stop
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | KafkaException | org.apache.kafka.common.KafkaException exception) {
                // Kafka is not reachable: the row stays unpublished and is retried next run
                log.warn("Kafka send failed; event {} remains unpublished ({})", eventId, exception.getClass().getSimpleName());
                return;
            }

            // Kafka confirmed: mark the row as published
            jdbc.update("UPDATE outbox_event SET published_at = now() WHERE id = ?", eventId);
            log.info("Published event {} to {}", eventId, KafkaTopicConfig.ACCESS_EVENTS_TOPIC);
        }
    }
}
