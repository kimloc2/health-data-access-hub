package dk.kimloc.workspace.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import dk.kimloc.workspace.TestEvents;
import dk.kimloc.workspace.TestcontainersConfiguration;
import dk.kimloc.workspace.event.ApplicationApprovedEvent;

// Integration tests with real Kafka and PostgreSQL containers (T11, T12).
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WorkspaceKafkaIntegrationTest {

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void t12_approvalOnKafkaEndsAsPublishedWorkspaceReady() throws Exception {
        ApplicationApprovedEvent event = TestEvents.validApproval();

        // Act: publish the approval exactly like access-api does (key = applicationId)
        kafkaTemplate.send(KafkaConfig.ACCESS_EVENTS_TOPIC, event.applicationId().toString(), TestEvents.toJson(event))
                .get();

        // Assert: within 30 s the listener created the workspace and the publisher sent WorkspaceReady
        boolean published = waitUntil(Duration.ofSeconds(30), () -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event WHERE aggregate_id = ? AND published_at IS NOT NULL",
                Integer.class, event.applicationId()) == 1);
        assertThat(published).isTrue();
    }

    @Test
    void t11_brokenEventGoesToDeadLetterTopic() throws Exception {
        // A unique marker so we find exactly our record in the DLT
        String marker = "broken-" + Instant.now().toEpochMilli();
        String brokenApproval = "{\"eventType\":\"ApplicationApproved\",\"marker\":\"" + marker + "\"}";

        // Act: publish an approval that breaks the contract
        kafkaTemplate.send(KafkaConfig.ACCESS_EVENTS_TOPIC, "broken-key", brokenApproval).get();

        // Assert: it arrives on the DLT (no retries for permanent errors, so this is quick)
        Properties overrides = new Properties();
        overrides.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("dlt-test-" + marker, "dlt-test", "", overrides)) {
            consumer.subscribe(List.of(KafkaConfig.DEAD_LETTER_TOPIC));

            boolean found = false;
            Instant deadline = Instant.now().plusSeconds(30);
            while (!found && Instant.now().isBefore(deadline)) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(1));
                for (ConsumerRecord<String, String> record : records) {
                    if (record.value() != null && record.value().contains(marker)) {
                        found = true;
                    }
                }
            }
            assertThat(found).isTrue();
        }
    }

    // A small condition that can be checked repeatedly
    private interface Condition {
        boolean isMet() throws Exception;
    }

    // Checks the condition every 500 ms until it is met or the time is up
    private boolean waitUntil(Duration timeout, Condition condition) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.isMet()) {
                return true;
            }
            Thread.sleep(500);
        }
        return false;
    }
}
