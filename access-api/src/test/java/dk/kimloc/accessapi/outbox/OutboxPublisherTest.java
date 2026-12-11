package dk.kimloc.accessapi.outbox;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Simulate producer failure, then recovery. Real Kafka outage testing is separate.
class OutboxPublisherTest {

    @Test
    @SuppressWarnings("unchecked")
    void failedSendIsNotMarkedPublishedAndSuccessfulRetryIs() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        UUID eventId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        String payload = "{}";
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("id", eventId, "aggregate_id", applicationId, "payload", payload)));
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("Broker unavailable"));
        CompletableFuture<SendResult<String, String>> recovered = CompletableFuture.completedFuture(null);
        when(kafka.send("access.events", applicationId.toString(), payload))
                .thenReturn(failed, recovered);

        OutboxPublisher publisher = new OutboxPublisher(jdbc, kafka);
        publisher.publishPendingEvents();
        verify(jdbc, never()).update(anyString(), eq(eventId));

        publisher.publishPendingEvents();
        verify(jdbc, times(1)).update(startsWith("UPDATE outbox_event"), eq(eventId));
        verify(kafka, times(2)).send("access.events", applicationId.toString(), payload);
    }
    @Test
    @SuppressWarnings("unchecked")
    void synchronousSendFailureLeavesEventUnpublished() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        UUID eventId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("id", eventId, "aggregate_id", applicationId, "payload", "{}")));
        when(kafka.send("access.events", applicationId.toString(), "{}"))
                .thenThrow(new org.springframework.kafka.KafkaException("Send failed"));
        new OutboxPublisher(jdbc, kafka).publishPendingEvents();
        verify(jdbc, never()).update(anyString(), eq(eventId));
    }
}
