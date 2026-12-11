package dk.kimloc.workspace.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import dk.kimloc.workspace.TestEvents;
import dk.kimloc.workspace.TestcontainersConfiguration;
import dk.kimloc.workspace.event.ApplicationApprovedEvent;
import dk.kimloc.workspace.outbox.OutboxRepository;

// Integration tests against a real PostgreSQL in a Testcontainer (T1-T4, T8, T9).
// Testcontainers starts PostgreSQL and Kafka automatically; Docker Desktop must be running.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WorkspaceServiceIntegrationTest {

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    private JdbcTemplate jdbc;

    // Real repository, but we can make one call fail on purpose (T8)
    @MockitoSpyBean
    private OutboxRepository outboxRepository;

    // Helpers: count rows for one application or one event
    private int workspacesFor(UUID applicationId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM workspace WHERE application_id = ?", Integer.class, applicationId);
    }

    private int outboxRowsFor(UUID applicationId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE aggregate_id = ?", Integer.class, applicationId);
    }

    private int processedRowsFor(UUID eventId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id = ?", Integer.class, eventId);
    }

    @Test
    void t1_validApprovalCreatesOneWorkspaceAndOneOutboxEvent() {
        ApplicationApprovedEvent event = TestEvents.validApproval();

        ProvisioningOutcome outcome = workspaceService.process(event);

        assertThat(outcome).isEqualTo(ProvisioningOutcome.CREATED);
        assertThat(workspacesFor(event.applicationId())).isEqualTo(1);
        assertThat(outboxRowsFor(event.applicationId())).isEqualTo(1);
    }

    @Test
    void t2_sameEventTwiceCreatesNoDuplicates() {
        ApplicationApprovedEvent event = TestEvents.validApproval();

        workspaceService.process(event);
        ProvisioningOutcome second = workspaceService.process(event);

        // Redelivery is a no-op
        assertThat(second).isEqualTo(ProvisioningOutcome.DUPLICATE_EVENT);
        assertThat(workspacesFor(event.applicationId())).isEqualTo(1);
        assertThat(outboxRowsFor(event.applicationId())).isEqualTo(1);
    }

    @Test
    void t3_sameApplicationWithNewEventIdCreatesNoExtraWorkspace() {
        ApplicationApprovedEvent first = TestEvents.validApproval();
        ApplicationApprovedEvent second = TestEvents.sameApplicationNewEventId(first);

        workspaceService.process(first);
        ProvisioningOutcome outcome = workspaceService.process(second);

        assertThat(outcome).isEqualTo(ProvisioningOutcome.DUPLICATE_APPLICATION);
        assertThat(workspacesFor(first.applicationId())).isEqualTo(1);
        assertThat(outboxRowsFor(first.applicationId())).isEqualTo(1);
    }

    @Test
    void t4_twoThreadsWithSameEventCreateOneWorkspace() throws Exception {
        ApplicationApprovedEvent event = TestEvents.validApproval();

        // Two threads handle the same event at the same time
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<ProvisioningOutcome> task = () -> workspaceService.process(event);
        List<Future<ProvisioningOutcome>> results = new ArrayList<>();
        results.add(pool.submit(task));
        results.add(pool.submit(task));

        // Collect both outcomes
        List<ProvisioningOutcome> outcomes = new ArrayList<>();
        for (Future<ProvisioningOutcome> result : results) {
            outcomes.add(result.get());
        }
        pool.shutdown();

        // Exactly one created, the other saw a duplicate; still one workspace
        assertThat(outcomes).containsExactlyInAnyOrder(ProvisioningOutcome.CREATED, ProvisioningOutcome.DUPLICATE_EVENT);
        assertThat(workspacesFor(event.applicationId())).isEqualTo(1);
    }

    @Test
    void t8_outboxFailureRollsBackEverything() {
        ApplicationApprovedEvent event = TestEvents.validApproval();

        // Make the outbox insert fail, after the workspace insert succeeded
        doThrow(new RuntimeException("Simulated outbox failure"))
                .when(outboxRepository).saveWorkspaceReady(any(), any(), any(), any());

        assertThatThrownBy(() -> workspaceService.process(event)).hasMessageContaining("Simulated");

        // Nothing may remain: no workspace and no processed_event, so a redelivery can try again
        assertThat(workspacesFor(event.applicationId())).isZero();
        assertThat(processedRowsFor(event.eventId())).isZero();
    }

    @Test
    void t9_expiredApprovalCreatesNoActiveWorkspaceAndNoReadyEvent() {
        ApplicationApprovedEvent event = TestEvents.expiredApproval();

        ProvisioningOutcome outcome = workspaceService.process(event);

        assertThat(outcome).isEqualTo(ProvisioningOutcome.EXPIRED_ON_ARRIVAL);
        String status = jdbc.queryForObject("SELECT status FROM workspace WHERE application_id = ?",
                String.class, event.applicationId());
        assertThat(status).isEqualTo("EXPIRED");
        assertThat(outboxRowsFor(event.applicationId())).isZero();
    }
}
