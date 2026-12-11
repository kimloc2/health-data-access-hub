package dk.kimloc.workspace.workspace;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import dk.kimloc.workspace.event.ApplicationApprovedEvent;

// SQL for the workspace table
@Repository
public class WorkspaceRepository {

    private final JdbcTemplate jdbc;

    public WorkspaceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Creates the workspace unless the application already has one.
    // Returns false when application_id already exists (UNIQUE constraint, 0 rows inserted).
    public boolean insertIfAbsent(UUID workspaceId, ApplicationApprovedEvent event, String status, Instant createdAt) {
        int insertedRows = jdbc.update(
                "INSERT INTO workspace (id, application_id, dataset_id, status, period_from, period_to, "
                        + "valid_until, correlation_id, source_event_id, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (application_id) DO NOTHING",
                workspaceId,
                event.applicationId(),
                event.datasetId(),
                status,
                toDatabaseTime(event.periodFrom()),
                toDatabaseTime(event.periodTo()),
                toDatabaseTime(event.validUntil()),
                event.correlationId(),
                event.eventId(),
                toDatabaseTime(createdAt));
        return insertedRows == 1;
    }

    // PostgreSQL's JDBC driver stores OffsetDateTime directly in a TIMESTAMPTZ column
    private OffsetDateTime toDatabaseTime(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
