package dk.kimloc.workspace;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import dk.kimloc.workspace.event.ApplicationApprovedEvent;

// Test data shared by unit and integration tests (fictive values only)
public final class TestEvents {

    private TestEvents() {
    }

    // A valid approval: period started yesterday, access ends in 20 days, period ends in 30 days
    public static ApplicationApprovedEvent validApproval() {
        Instant now = Instant.now();
        return new ApplicationApprovedEvent(
                UUID.randomUUID(),
                "ApplicationApproved",
                1,
                UUID.randomUUID().toString(),
                UUID.randomUUID(),
                "LAB-2025",
                now.minus(1, ChronoUnit.DAYS),
                now.plus(30, ChronoUnit.DAYS),
                now.plus(20, ChronoUnit.DAYS),
                now);
    }

    // An approval whose access already ended (whole period lies in the past)
    public static ApplicationApprovedEvent expiredApproval() {
        Instant now = Instant.now();
        return new ApplicationApprovedEvent(
                UUID.randomUUID(),
                "ApplicationApproved",
                1,
                UUID.randomUUID().toString(),
                UUID.randomUUID(),
                "MED-2025",
                now.minus(60, ChronoUnit.DAYS),
                now.minus(10, ChronoUnit.DAYS),
                now.minus(20, ChronoUnit.DAYS),
                now.minus(60, ChronoUnit.DAYS));
    }

    // Same application as the given event, but a new eventId (e.g. access-api published twice)
    public static ApplicationApprovedEvent sameApplicationNewEventId(ApplicationApprovedEvent original) {
        return new ApplicationApprovedEvent(
                UUID.randomUUID(),
                original.eventType(),
                original.eventVersion(),
                original.correlationId(),
                original.applicationId(),
                original.datasetId(),
                original.periodFrom(),
                original.periodTo(),
                original.validUntil(),
                original.occurredAt());
    }

    // The JSON text access-api puts on Kafka for the given event
    public static String toJson(ApplicationApprovedEvent event) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"correlationId":"%s",
                 "applicationId":"%s","datasetId":"%s","periodFrom":"%s","periodTo":"%s",
                 "validUntil":"%s","occurredAt":"%s"}
                """.formatted(event.eventId(), event.eventType(), event.eventVersion(), event.correlationId(),
                event.applicationId(), event.datasetId(), event.periodFrom(), event.periodTo(),
                event.validUntil(), event.occurredAt());
    }
}
