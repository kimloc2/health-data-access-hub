package dk.kimloc.workspace.outbox;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import dk.kimloc.workspace.event.ApplicationApprovedEvent;

// SQL for the outbox_event table
@Repository
public class OutboxRepository {

    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Saves a WorkspaceReady event (contract version 1) in the outbox.
    // Runs inside the caller's transaction, so it is saved together with the workspace or not at all.
    // PostgreSQL builds the JSON; the ::text casts tell it the type of each parameter.
    // No tokens, passwords, researcher ids or decision reasons are included.
    public void saveWorkspaceReady(UUID outboxEventId, UUID workspaceId, ApplicationApprovedEvent approved, Instant occurredAt) {
        jdbc.update(
                "INSERT INTO outbox_event (id, event_type, aggregate_id, payload, created_at) "
                        + "VALUES (?, 'WorkspaceReady', ?, jsonb_build_object("
                        + "'eventId', ?::text, "
                        + "'eventType', 'WorkspaceReady', "
                        + "'eventVersion', 1, "
                        + "'correlationId', ?::text, "
                        + "'applicationId', ?::text, "
                        + "'workspaceId', ?::text, "
                        + "'datasetId', ?::text, "
                        + "'periodFrom', ?::text, "
                        + "'validUntil', ?::text, "
                        + "'occurredAt', ?::text), ?)",
                outboxEventId,
                approved.applicationId(),
                outboxEventId,
                approved.correlationId(),
                approved.applicationId(),
                workspaceId,
                approved.datasetId(),
                approved.periodFrom().toString(),
                approved.validUntil().toString(),
                occurredAt.toString(),
                OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC));
    }
}
