package dk.kimloc.workspace.workspace;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// SQL for the processed_event table (idempotency)
@Repository
public class ProcessedEventRepository {

    private final JdbcTemplate jdbc;

    public ProcessedEventRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Records the event as handled. Returns false if it was already recorded.
    // ON CONFLICT DO NOTHING: a second insert of the same event_id changes 0 rows.
    // If two threads insert the same id at once, PostgreSQL makes the second wait
    // for the first to commit and then insert 0 rows - no extra locking needed.
    public boolean markProcessed(UUID eventId, String eventType, Instant processedAt) {
        int insertedRows = jdbc.update(
                "INSERT INTO processed_event (event_id, event_type, outcome, processed_at) "
                        + "VALUES (?, ?, 'CREATED', ?) ON CONFLICT (event_id) DO NOTHING",
                eventId, eventType, toDatabaseTime(processedAt));
        return insertedRows == 1;
    }

    // Updates the outcome when the event did not create a workspace
    public void recordOutcome(UUID eventId, ProvisioningOutcome outcome) {
        jdbc.update("UPDATE processed_event SET outcome = ? WHERE event_id = ?", outcome.name(), eventId);
    }

    // PostgreSQL's JDBC driver stores OffsetDateTime directly in a TIMESTAMPTZ column
    private OffsetDateTime toDatabaseTime(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
