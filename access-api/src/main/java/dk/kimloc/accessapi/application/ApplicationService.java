package dk.kimloc.accessapi.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Business logic for access applications
@Service
public class ApplicationService {

    // Spring's helper for plain SQL (we keep SQL visible instead of hiding it behind JPA)
    private final JdbcTemplate jdbc;

    // Constructor injection: Spring passes in the JdbcTemplate
    public ApplicationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // One database transaction: the application row and the outbox event
    // are saved together, or neither is saved (no lost events, no orphan events)
    @Transactional
    public UUID submit(String researcherSub, String datasetId, String purpose) {

        // Check that the dataset exists, so the caller gets 400 instead of a database error
        Integer datasetCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dataset WHERE id = ?", Integer.class, datasetId);
        if (datasetCount == null || datasetCount == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown dataset: " + datasetId);
        }

        // New ids for the application and for the event
        UUID applicationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        // Save the application with status SUBMITTED
        jdbc.update(
                "INSERT INTO access_application (id, dataset_id, researcher_sub, purpose, status, created_at) "
                        + "VALUES (?, ?, ?, ?, 'SUBMITTED', now())",
                applicationId, datasetId, researcherSub, purpose);

        // Save the event in the outbox; Postgres builds the JSON payload (jsonb_build_object)
        // The ::text casts tell Postgres the type of each parameter
        jdbc.update(
                "INSERT INTO outbox_event (id, event_type, aggregate_id, payload, created_at) "
                        + "VALUES (?, 'ApplicationSubmitted', ?, "
                        + "jsonb_build_object('eventId', ?::text, 'eventType', 'ApplicationSubmitted', "
                        + "'applicationId', ?::text, 'datasetId', ?::text, 'researcherSub', ?::text), now())",
                eventId, applicationId, eventId, applicationId, datasetId, researcherSub);

        return applicationId;
    }
}
