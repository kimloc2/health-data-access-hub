package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Owns the application lifecycle and its atomic database writes.
@Service
public class ApplicationService {

    private static final int LIST_LIMIT = 100;
    private static final String SELECT_DETAILS = """
            SELECT id, dataset_id, researcher_sub, purpose, status, period_from,
                   period_to, valid_until, created_at, decided_at, decision_reason
            FROM access_application
            """;

    // Read timestamps as OffsetDateTime, including nullable legacy fields.
    private static final RowMapper<ApplicationDetails> DETAILS_MAPPER = (row, rowNumber) ->
            new ApplicationDetails(row.getObject("id", UUID.class), row.getString("dataset_id"),
                    row.getString("researcher_sub"), row.getString("purpose"), row.getString("status"),
                    row.getObject("period_from", OffsetDateTime.class),
                    row.getObject("period_to", OffsetDateTime.class),
                    row.getObject("valid_until", OffsetDateTime.class),
                    row.getObject("created_at", OffsetDateTime.class),
                    row.getObject("decided_at", OffsetDateTime.class),
                    row.getString("decision_reason"));

    private final JdbcTemplate jdbc;

    public ApplicationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID submit(String researcherSub, SubmitApplicationRequest request) {
        // Normalize to the database timestamp precision before comparing or persisting.
        OffsetDateTime periodFrom = normalize(request.periodFrom());
        OffsetDateTime periodTo = normalize(request.periodTo());
        if (periodFrom == null || periodTo == null || !periodTo.isAfter(periodFrom)) {
            throw badRequest("periodTo must be after periodFrom");
        }

        Integer datasetCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dataset WHERE id = ?", Integer.class, request.datasetId());
        if (datasetCount == null || datasetCount == 0) {
            throw badRequest("Unknown dataset");
        }

        UUID applicationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OffsetDateTime occurredAt = now();

        // Persist submission and event together. Kafka is not called inside this transaction.
        jdbc.update("""
                INSERT INTO access_application
                    (id, dataset_id, researcher_sub, purpose, status, period_from, period_to, created_at)
                VALUES (?, ?, ?, ?, 'SUBMITTED', ?, ?, ?)
                """, applicationId, request.datasetId(), researcherSub, request.purpose(),
                periodFrom, periodTo, occurredAt);

        // Preserve the legacy researcherSub field only for ApplicationSubmitted.
        jdbc.update("""
                INSERT INTO outbox_event (id, event_type, aggregate_id, payload, created_at)
                VALUES (?, 'ApplicationSubmitted', ?,
                    jsonb_build_object('eventId', ?::text, 'eventType', 'ApplicationSubmitted',
                        'eventVersion', 1, 'correlationId', ?::text, 'applicationId', ?::text,
                        'datasetId', ?::text, 'researcherSub', ?::text, 'occurredAt', ?::text), ?)
                """, eventId, applicationId, eventId, applicationId, applicationId,
                request.datasetId(), researcherSub, occurredAt.toInstant().toString(), occurredAt);
        return applicationId;
    }

    @Transactional(readOnly = true)
    public ApplicationList ownApplications(String researcherSub) {
        // Filter ownership in SQL; the caller cannot override the authenticated identity.
        List<ApplicationDetails> rows = jdbc.query(SELECT_DETAILS + """
                WHERE researcher_sub = ? ORDER BY created_at DESC, id LIMIT ?
                """, DETAILS_MAPPER, researcherSub, LIST_LIMIT + 1);
        return bounded(rows);
    }

    @Transactional(readOnly = true)
    public ApplicationList queue(String officerSub) {
        // Show only pending applications from other people, even for dual-role users.
        List<ApplicationDetails> rows = jdbc.query(SELECT_DETAILS + """
                WHERE status = 'SUBMITTED' AND researcher_sub <> ?
                ORDER BY created_at, id LIMIT ?
                """, DETAILS_MAPPER, officerSub, LIST_LIMIT + 1);
        return bounded(rows);
    }

    @Transactional
    public ApplicationResponse decide(UUID applicationId, String officerSub, DecisionRequest request) {
        // Read first to distinguish missing, forbidden and already-decided applications.
        List<ApplicationDetails> matches = jdbc.query(SELECT_DETAILS + " WHERE id = ?",
                DETAILS_MAPPER, applicationId);
        if (matches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found");
        }
        ApplicationDetails application = matches.getFirst();
        if (application.researcherSub().equals(officerSub)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot decide own application");
        }
        if (!"SUBMITTED".equals(application.status())) {
            throw conflict();
        }

        // Validate domain rules before writing, with the same precision as PostgreSQL.
        OffsetDateTime decidedAt = now();
        OffsetDateTime validUntil = normalize(request.validUntil());
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (request.decision() == null || reason.isBlank() || reason.length() > 1000) {
            throw badRequest("A decision and a non-empty reason are required");
        }
        if (request.decision() == DecisionRequest.Decision.APPROVED) {
            if (application.periodFrom() == null || application.periodTo() == null
                    || validUntil == null || !validUntil.isAfter(application.periodFrom())
                    || validUntil.isAfter(application.periodTo()) || !validUntil.isAfter(decidedAt)) {
                throw badRequest("Approval requires a future expiry within the requested interval");
            }
        } else if (validUntil != null) {
            throw badRequest("Rejection must not include validUntil");
        }

        String status = request.decision().name();
        // Atomic update: only one concurrent officer can transition SUBMITTED.
        int updated = jdbc.update("""
                UPDATE access_application
                SET status = ?, decided_by = ?, decided_at = ?, decision_reason = ?, valid_until = ?
                WHERE id = ? AND status = 'SUBMITTED' AND researcher_sub <> ?
                """, status, officerSub, decidedAt, reason, validUntil, applicationId, officerSub);
        if (updated == 0) {
            throw conflict();
        }

        // Audit is authoritative in this service and is committed with the decision.
        jdbc.update("""
                INSERT INTO application_audit
                    (id, application_id, actor_sub, action, previous_status, new_status, reason, created_at)
                VALUES (?, ?, ?, ?, 'SUBMITTED', ?, ?, ?)
                """, UUID.randomUUID(), applicationId, officerSub, status, status, reason, decidedAt);

        // A failure here rolls back both the decision and its audit record.
        writeDecisionEvent(application, status, validUntil, decidedAt);
        return new ApplicationResponse(applicationId, status);
    }

    private void writeDecisionEvent(ApplicationDetails application, String status,
            OffsetDateTime validUntil, OffsetDateTime occurredAt) {
        UUID eventId = UUID.randomUUID();
        UUID applicationId = application.id();
        String eventType = "APPROVED".equals(status) ? "ApplicationApproved" : "ApplicationRejected";

        // The versioned event is a minimal contract, without the decision reason or actor.
        // Rejections carry null validUntil and may have null legacy period boundaries.
        jdbc.update("""
                INSERT INTO outbox_event (id, event_type, aggregate_id, payload, created_at)
                VALUES (?, ?, ?, jsonb_build_object(
                    'eventId', ?::text, 'eventType', ?::text, 'eventVersion', 1,
                    'correlationId', ?::text, 'applicationId', ?::text, 'datasetId', ?::text,
                    'periodFrom', ?::text, 'periodTo', ?::text, 'validUntil', ?::text,
                    'occurredAt', ?::text), ?)
                """, eventId, eventType, applicationId, eventId, eventType, applicationId,
                applicationId, application.datasetId(), asInstant(application.periodFrom()),
                asInstant(application.periodTo()), asInstant(validUntil),
                asInstant(occurredAt), occurredAt);
    }

    private static ApplicationList bounded(List<ApplicationDetails> rows) {
        boolean truncated = rows.size() > LIST_LIMIT;
        int size = Math.min(rows.size(), LIST_LIMIT);
        return new ApplicationList(List.copyOf(rows.subList(0, size)), LIST_LIMIT, truncated);
    }

    private static OffsetDateTime normalize(OffsetDateTime timestamp) {
        return timestamp == null ? null : timestamp.withOffsetSameInstant(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.MICROS);
    }

    private static OffsetDateTime now() {
        return normalize(OffsetDateTime.now(ZoneOffset.UTC));
    }

    private static String asInstant(OffsetDateTime timestamp) {
        return timestamp == null ? null : timestamp.toInstant().toString();
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Application is no longer submitted");
    }
}
