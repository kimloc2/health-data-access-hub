package dk.kimloc.workspace.workspace;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dk.kimloc.workspace.event.ApplicationApprovedEvent;
import dk.kimloc.workspace.outbox.OutboxRepository;

// Business logic: turn one approved application into exactly one simulated workspace.
@Service
public class WorkspaceService {

    // Status values stored in the workspace table
    static final String STATUS_PROVISIONED = "PROVISIONED";
    static final String STATUS_EXPIRED = "EXPIRED";

    private final ProcessedEventRepository processedEvents;
    private final WorkspaceRepository workspaces;
    private final OutboxRepository outbox;

    // Constructor injection: Spring passes in the three repositories
    public WorkspaceService(ProcessedEventRepository processedEvents,
                            WorkspaceRepository workspaces,
                            OutboxRepository outbox) {
        this.processedEvents = processedEvents;
        this.workspaces = workspaces;
        this.outbox = outbox;
    }

    // ONE database transaction: processed_event, workspace and outbox row are saved together, or nothing.
    // Any exception rolls everything back, and Kafka then redelivers the event.
    @Transactional
    public ProvisioningOutcome process(ApplicationApprovedEvent event) {
        Instant now = Instant.now();

        // Step 1: idempotency. Seen this eventId before? Then do nothing (safe redelivery).
        boolean firstTime = processedEvents.markProcessed(event.eventId(), event.eventType(), now);
        if (!firstTime) {
            return ProvisioningOutcome.DUPLICATE_EVENT;
        }

        // Step 2: has the approval already run out? Then no active access may be created.
        boolean expired = !event.validUntil().isAfter(now);
        String status = expired ? STATUS_EXPIRED : STATUS_PROVISIONED;

        // Step 3: create the workspace, unless this application already has one
        UUID workspaceId = UUID.randomUUID();
        boolean created = workspaces.insertIfAbsent(workspaceId, event, status, now);
        if (!created) {
            processedEvents.recordOutcome(event.eventId(), ProvisioningOutcome.DUPLICATE_APPLICATION);
            return ProvisioningOutcome.DUPLICATE_APPLICATION;
        }

        // Step 4: an expired approval is stored for traceability, but never announced as ready
        if (expired) {
            processedEvents.recordOutcome(event.eventId(), ProvisioningOutcome.EXPIRED_ON_ARRIVAL);
            return ProvisioningOutcome.EXPIRED_ON_ARRIVAL;
        }

        // Step 5: save WorkspaceReady in the outbox; the publisher sends it to Kafka after commit
        outbox.saveWorkspaceReady(UUID.randomUUID(), workspaceId, event, now);
        return ProvisioningOutcome.CREATED;
    }
}
