package dk.kimloc.workspace.event;

import java.time.Instant;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

// Turns the JSON text from Kafka into Java records and checks the contract rules.
// Every problem becomes an InvalidEventException (permanent error, no retry).
@Component
public class EventParser {

    // The only event type that creates a workspace
    public static final String APPLICATION_APPROVED = "ApplicationApproved";

    // The only contract version we understand
    public static final int SUPPORTED_VERSION = 1;

    // Spring Boot's JSON mapper (Jackson 3 in Spring Boot 4)
    private final JsonMapper jsonMapper;

    // Constructor injection: Spring passes in its JsonMapper
    public EventParser(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    // Reads only eventType, so the listener can ignore events that are not for us
    public String readEventType(String json) {
        EventEnvelope envelope = readEnvelope(json);
        if (envelope.eventType() == null || envelope.eventType().isBlank()) {
            throw new InvalidEventException("Missing field: eventType");
        }
        return envelope.eventType();
    }

    // Reads a full ApplicationApproved event and checks every rule of contract version 1
    public ApplicationApprovedEvent parseApproved(String json) {
        ApplicationApprovedEvent event = readApproved(json);
        validate(event);
        return event;
    }

    // JSON -> EventEnvelope; any parsing problem is a permanent error
    private EventEnvelope readEnvelope(String json) {
        requireText(json);
        try {
            return jsonMapper.readValue(json, EventEnvelope.class);
        } catch (RuntimeException exception) {
            throw new InvalidEventException("Event is not valid JSON");
        }
    }

    // JSON -> ApplicationApprovedEvent; wrong types (e.g. a bad UUID) are permanent errors
    private ApplicationApprovedEvent readApproved(String json) {
        requireText(json);
        try {
            return jsonMapper.readValue(json, ApplicationApprovedEvent.class);
        } catch (RuntimeException exception) {
            throw new InvalidEventException("Event does not match the ApplicationApproved contract");
        }
    }

    // An empty Kafka message is never valid
    private void requireText(String json) {
        if (json == null || json.isBlank()) {
            throw new InvalidEventException("Event is empty");
        }
    }

    // All contract rules for ApplicationApproved version 1
    private void validate(ApplicationApprovedEvent event) {
        // Every field is mandatory
        requireField(event.eventId(), "eventId");
        requireField(event.eventType(), "eventType");
        requireField(event.eventVersion(), "eventVersion");
        requireField(event.correlationId(), "correlationId");
        requireField(event.applicationId(), "applicationId");
        requireField(event.datasetId(), "datasetId");
        requireField(event.periodFrom(), "periodFrom");
        requireField(event.periodTo(), "periodTo");
        requireField(event.validUntil(), "validUntil");
        requireField(event.occurredAt(), "occurredAt");

        // The record must really be an approval
        if (!APPLICATION_APPROVED.equals(event.eventType())) {
            throw new InvalidEventException("Expected eventType " + APPLICATION_APPROVED);
        }

        // Unknown versions are rejected instead of being guessed
        if (event.eventVersion() != SUPPORTED_VERSION) {
            throw new InvalidEventException("Unsupported eventVersion " + event.eventVersion());
        }

        // The period must start before it ends
        Instant periodFrom = event.periodFrom();
        Instant periodTo = event.periodTo();
        if (!periodFrom.isBefore(periodTo)) {
            throw new InvalidEventException("periodFrom must be before periodTo");
        }

        // Access must end after the period starts and never after the period ends
        Instant validUntil = event.validUntil();
        if (!validUntil.isAfter(periodFrom) || validUntil.isAfter(periodTo)) {
            throw new InvalidEventException("validUntil must be after periodFrom and not after periodTo");
        }
    }

    // A missing field (null) or an empty text is a broken contract
    private void requireField(Object value, String fieldName) {
        if (value == null) {
            throw new InvalidEventException("Missing field: " + fieldName);
        }
        if (value instanceof String text && text.isBlank()) {
            throw new InvalidEventException("Empty field: " + fieldName);
        }
    }
}
