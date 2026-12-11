package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.time.Duration;
import java.util.Properties;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.kafka.KafkaContainer;
import dk.kimloc.accessapi.outbox.OutboxPublisher;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

// Run explicitly with -Dtest=ApplicationDatabaseIT test. Docker is required.
// A disposable database and real transaction proxy replace mocks.
// Never connect this test to the demo database.
class ApplicationDatabaseIT {

    private static PostgreSQLContainer postgres;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static ApplicationService service;
    private OffsetDateTime periodFrom;
    private OffsetDateTime periodTo;

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TestConfig {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(postgres.getJdbcUrl(),
                    postgres.getUsername(), postgres.getPassword());
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        DataSourceTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        ApplicationService applicationService(JdbcTemplate jdbcTemplate) {
            return new ApplicationService(jdbcTemplate);
        }
    }

    @BeforeAll
    static void startDatabase() {
        postgres = new PostgreSQLContainer("postgres:17");
        postgres.start();
        context = new AnnotationConfigApplicationContext(TestConfig.class);
        jdbc = context.getBean(JdbcTemplate.class);
        service = context.getBean(ApplicationService.class);
        DataSource dataSource = context.getBean(DataSource.class);

        // Upgrade real V1 data, rather than only testing a fresh V2 installation.
        Flyway.configure().dataSource(dataSource).target("1").load().migrate();
        UUID legacyId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO access_application
                    (id, dataset_id, researcher_sub, purpose, status, created_at)
                VALUES (?, 'LAB-2025', 'legacy', 'Legacy test', 'SUBMITTED', now())
                """, legacyId);
        Flyway.configure().dataSource(dataSource).load().migrate();

        assertEquals(1, count("""
                SELECT count(*) FROM access_application
                WHERE id = ? AND period_from IS NULL AND period_to IS NULL
                """, legacyId));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM flyway_schema_history
                WHERE version = '2' AND success
                """, Integer.class));
    }

    @AfterAll
    static void stopDatabase() {
        try {
            if (context != null) {
                context.close();
            }
        } finally {
            if (postgres != null) {
                postgres.stop();
            }
        }
    }

    @BeforeEach
    void reset() {
        // Remove only disposable test data, in foreign key order.
        jdbc.update("DELETE FROM application_audit");
        jdbc.update("DELETE FROM outbox_event");
        jdbc.update("DELETE FROM access_application");
        periodFrom = OffsetDateTime.now(ZoneOffset.UTC).plusDays(1).truncatedTo(ChronoUnit.MICROS);
        periodTo = periodFrom.plusDays(30);
    }

    private UUID submit(String owner) {
        return service.submit(owner, new SubmitApplicationRequest(
                "LAB-2025", "Integration test", periodFrom, periodTo));
    }

    private DecisionRequest approve() {
        return new DecisionRequest(DecisionRequest.Decision.APPROVED, "Approved", periodTo);
    }

    private static int count(String sql, UUID applicationId) {
        return jdbc.queryForObject(sql, Integer.class, applicationId);
    }

    private String status(UUID applicationId) {
        return jdbc.queryForObject("SELECT status FROM access_application WHERE id = ?",
                String.class, applicationId);
    }

    @Test
    void approvalCommitsDecisionAuditAndVersionedOutbox() {
        UUID id = submit("researcher");
        assertEquals("APPROVED", service.decide(id, "officer", approve()).status());
        assertEquals("APPROVED", status(id));
        assertEquals(1, count("SELECT count(*) FROM application_audit WHERE application_id = ?", id));
        assertEquals(1, count("""
                SELECT count(*) FROM outbox_event WHERE aggregate_id = ?
                  AND event_type = 'ApplicationApproved' AND published_at IS NULL
                  AND payload->>'eventVersion' = '1'
                  AND payload->>'correlationId' = aggregate_id::text
                  AND payload->>'applicationId' = aggregate_id::text
                  AND payload->>'validUntil' IS NOT NULL
                  AND NOT jsonb_exists(payload, 'reason')
                """, id));
    }

    @Test
    void rejectionDoesNotGrantValidity() {
        UUID id = submit("researcher");
        service.decide(id, "officer", new DecisionRequest(
                DecisionRequest.Decision.REJECTED, "Not sufficient", null));
        assertEquals("REJECTED", status(id));
        assertEquals(1, count("""
                SELECT count(*) FROM access_application WHERE id = ? AND valid_until IS NULL
                """, id));
        assertEquals(1, count("""
                SELECT count(*) FROM outbox_event
                WHERE aggregate_id = ? AND event_type = 'ApplicationRejected'
                """, id));
    }

    @Test
    void ownDataAndOfficerQueueAreIsolated() {
        UUID own = submit("researcher-a");
        UUID other = submit("researcher-b");
        assertEquals(List.of(own), service.ownApplications("researcher-a")
                .items().stream().map(ApplicationDetails::id).toList());
        assertEquals(List.of(other), service.queue("researcher-a")
                .items().stream().map(ApplicationDetails::id).toList());
    }

    @Test
    void auditFailureRollsBackDecision() {
        UUID id = submit("researcher");
        // Inject a real constraint violation, not a mocked exception.
        jdbc.execute("""
                ALTER TABLE application_audit ADD CONSTRAINT test_audit_failure
                CHECK (actor_sub <> 'failing-officer')
                """);
        try {
            assertThrows(DataAccessException.class,
                    () -> service.decide(id, "failing-officer", approve()));
            assertUnchanged(id);
        } finally {
            jdbc.execute("ALTER TABLE application_audit DROP CONSTRAINT test_audit_failure");
        }
    }

    @Test
    void outboxFailureRollsBackBothDecisionAndAudit() {
        UUID id = submit("researcher");
        jdbc.execute("""
                ALTER TABLE outbox_event ADD CONSTRAINT test_outbox_failure
                CHECK (event_type <> 'ApplicationApproved')
                """);
        try {
            assertThrows(DataAccessException.class,
                    () -> service.decide(id, "officer", approve()));
            assertUnchanged(id);
        } finally {
            jdbc.execute("ALTER TABLE outbox_event DROP CONSTRAINT test_outbox_failure");
        }
    }

    private void assertUnchanged(UUID id) {
        assertEquals("SUBMITTED", status(id));
        assertEquals(0, count("SELECT count(*) FROM application_audit WHERE application_id = ?", id));
        assertEquals(1, count("SELECT count(*) FROM outbox_event WHERE aggregate_id = ?", id));
    }

    @Test
    void onlyOneConcurrentDecisionCommits() throws Exception {
        UUID id = submit("researcher");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> compete(id, "officer-a", ready, start));
            var second = pool.submit(() -> compete(id, "officer-b", ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int firstStatus = first.get(20, TimeUnit.SECONDS);
            int secondStatus = second.get(20, TimeUnit.SECONDS);
            assertEquals(List.of(200, 409), List.of(firstStatus, secondStatus).stream().sorted().toList());
            assertEquals("APPROVED", status(id));
            assertEquals(1, count("SELECT count(*) FROM application_audit WHERE application_id = ?", id));
            assertEquals(1, count("""
                    SELECT count(*) FROM outbox_event
                    WHERE aggregate_id = ? AND event_type = 'ApplicationApproved'
                    """, id));
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    private int compete(UUID id, String officer, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Start signal missing");
        }
        try {
            service.decide(id, officer, approve());
            return 200;
        } catch (ResponseStatusException exception) {
            return exception.getStatusCode().value();
        }
    }

    @Test
    void databaseRejectsInvalidPeriod() {
        UUID id = submit("researcher");
        assertThrows(DataAccessException.class, () -> jdbc.update("""
                UPDATE access_application SET period_to = period_from WHERE id = ?
                """, id));
    }
    @Test
    void committedDecisionSurvivesRealBrokerOutage() throws Exception {
        // Start a separate real broker. Pausing it simulates unavailability without
        // changing its advertised address or deleting its data.
        try (KafkaContainer kafka = new KafkaContainer("apache/kafka:4.1.0")) {
            kafka.start();
            String bootstrap = kafka.getBootstrapServers();
            String topic = "access.events";
            try (Admin admin = Admin.create(Map.of("bootstrap.servers", bootstrap))) {
                admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1)))
                        .all().get(20, TimeUnit.SECONDS);
            }

            Map<String, Object> producerProperties = Map.of(
                    "bootstrap.servers", bootstrap,
                    "key.serializer", StringSerializer.class,
                    "value.serializer", StringSerializer.class,
                    "acks", "all",
                    "enable.idempotence", true,
                    "max.block.ms", 5000,
                    "request.timeout.ms", 3000,
                    "delivery.timeout.ms", 8000);
            var factory = new DefaultKafkaProducerFactory<String, String>(producerProperties);
            try {
                var publisher = new OutboxPublisher(jdbc, new KafkaTemplate<>(factory));
                UUID id = submit("researcher");
                publisher.publishPendingEvents();
                assertEquals(1, count("""
                        SELECT count(*) FROM outbox_event
                        WHERE aggregate_id = ? AND published_at IS NOT NULL
                        """, id));

                var docker = DockerClientFactory.instance().client();
                docker.pauseContainerCmd(kafka.getContainerId()).exec();
                try {
                    // The decision must commit even when no Kafka broker can answer.
                    service.decide(id, "officer", approve());
                    publisher.publishPendingEvents();
                    assertEquals("APPROVED", status(id));
                    assertEquals(1, count("SELECT count(*) FROM application_audit WHERE application_id = ?", id));
                    assertEquals(1, pendingApproval(id));
                } finally {
                    docker.unpauseContainerCmd(kafka.getContainerId()).exec();
                }

                // Retry using the same publisher and persisted event, not a new approval.
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
                while (pendingApproval(id) != 0 && System.nanoTime() < deadline) {
                    publisher.publishPendingEvents();
                    if (pendingApproval(id) != 0) {
                        Thread.sleep(500);
                    }
                }
                assertEquals(0, pendingApproval(id));
                assertEquals(1, count("""
                        SELECT count(*) FROM outbox_event WHERE aggregate_id = ?
                          AND event_type = 'ApplicationApproved' AND published_at IS NOT NULL
                        """, id));

                // Verify a real consumer can read the approval, not just a DB flag.
                // Duplicates are permitted because delivery is at least once.
                Properties consumerProperties = new Properties();
                consumerProperties.put("bootstrap.servers", bootstrap);
                consumerProperties.put("key.deserializer", StringDeserializer.class.getName());
                consumerProperties.put("value.deserializer", StringDeserializer.class.getName());
                consumerProperties.put("enable.auto.commit", "false");
                try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProperties)) {
                    TopicPartition partition = new TopicPartition(topic, 0);
                    consumer.assign(List.of(partition));
                    consumer.seekToBeginning(List.of(partition));
                    boolean received = false;
                    long readDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                    while (!received && System.nanoTime() < readDeadline) {
                        for (var record : consumer.poll(Duration.ofMillis(500))) {
                            if (id.toString().equals(record.key())
                                    && record.value().contains("ApplicationApproved")) {
                                received = true;
                            }
                        }
                    }
                    assertTrue(received, "The committed approval must reach Kafka after recovery");
                }
            } finally {
                factory.destroy();
            }
        }
    }

    private int pendingApproval(UUID id) {
        return count("""
                SELECT count(*) FROM outbox_event WHERE aggregate_id = ?
                  AND event_type = 'ApplicationApproved' AND published_at IS NULL
                """, id);
    }
}
