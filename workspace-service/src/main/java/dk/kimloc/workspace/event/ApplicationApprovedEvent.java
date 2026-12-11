package dk.kimloc.workspace.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// Input contract, version 1: published by access-api when an application is approved.
// A record is an immutable data class: fields, constructor and getters are generated.
// Unknown extra fields are ignored, so access-api may add fields without breaking us.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ApplicationApprovedEvent(
        // Unique id of this event (used for idempotency)
        UUID eventId,
        // Always "ApplicationApproved" for this record
        String eventType,
        // Contract version; only 1 is supported
        Integer eventVersion,
        // Follows the business flow across services
        String correlationId,
        // The approved application (also the Kafka message key)
        UUID applicationId,
        // The dataset the researcher was approved for
        String datasetId,
        // The requested access period
        Instant periodFrom,
        Instant periodTo,
        // When the approved access ends (never after periodTo)
        Instant validUntil,
        // When the approval happened
        Instant occurredAt) {
}
