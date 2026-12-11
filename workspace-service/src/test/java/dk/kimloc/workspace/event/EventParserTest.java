package dk.kimloc.workspace.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import dk.kimloc.workspace.TestEvents;
import tools.jackson.databind.json.JsonMapper;

// Unit tests: contract rules for ApplicationApproved (T6, T7). No Spring, no database, no Kafka.
class EventParserTest {

    // A plain JSON mapper is enough here; the parser is created directly
    private final EventParser parser = new EventParser(JsonMapper.builder().build());

    @Test
    void validApprovalIsParsed() {
        // Arrange: a valid event as JSON
        ApplicationApprovedEvent original = TestEvents.validApproval();

        // Act
        ApplicationApprovedEvent parsed = parser.parseApproved(TestEvents.toJson(original));

        // Assert: the important fields survived the trip through JSON
        assertThat(parsed.eventId()).isEqualTo(original.eventId());
        assertThat(parsed.applicationId()).isEqualTo(original.applicationId());
        assertThat(parsed.validUntil()).isEqualTo(original.validUntil());
    }

    @Test
    void unknownExtraFieldIsIgnored() {
        // access-api may add fields later without breaking this service
        String json = TestEvents.toJson(TestEvents.validApproval()).replace("{\"eventId\"", "{\"newField\":\"x\",\"eventId\"");

        assertThat(parser.parseApproved(json).datasetId()).isEqualTo("LAB-2025");
    }

    @Test
    void missingFieldIsRejected() {
        // Remove datasetId from the JSON
        String json = TestEvents.toJson(TestEvents.validApproval()).replace("\"datasetId\":\"LAB-2025\",", "");

        assertThatThrownBy(() -> parser.parseApproved(json))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("datasetId");
    }

    @Test
    void unknownVersionIsRejected() {
        String json = TestEvents.toJson(TestEvents.validApproval()).replace("\"eventVersion\":1", "\"eventVersion\":2");

        assertThatThrownBy(() -> parser.parseApproved(json))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventVersion");
    }

    @Test
    void validUntilAfterPeriodToIsRejected() {
        // Build an event where access lasts longer than the requested period
        ApplicationApprovedEvent valid = TestEvents.validApproval();
        ApplicationApprovedEvent tooLong = new ApplicationApprovedEvent(valid.eventId(), valid.eventType(),
                valid.eventVersion(), valid.correlationId(), valid.applicationId(), valid.datasetId(),
                valid.periodFrom(), valid.periodTo(), valid.periodTo().plusSeconds(60), valid.occurredAt());

        assertThatThrownBy(() -> parser.parseApproved(TestEvents.toJson(tooLong)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("validUntil");
    }

    @Test
    void periodEndingBeforeItStartsIsRejected() {
        // Swap periodFrom and periodTo
        ApplicationApprovedEvent valid = TestEvents.validApproval();
        ApplicationApprovedEvent reversed = new ApplicationApprovedEvent(valid.eventId(), valid.eventType(),
                valid.eventVersion(), valid.correlationId(), valid.applicationId(), valid.datasetId(),
                valid.periodTo(), valid.periodFrom(), valid.validUntil(), valid.occurredAt());

        assertThatThrownBy(() -> parser.parseApproved(TestEvents.toJson(reversed)))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("periodFrom");
    }

    @Test
    void brokenJsonIsRejected() {
        assertThatThrownBy(() -> parser.parseApproved("{not json"))
                .isInstanceOf(InvalidEventException.class);
    }

    @Test
    void badUuidIsRejected() {
        String json = TestEvents.toJson(TestEvents.validApproval()).replaceFirst("\"eventId\":\"[^\"]+\"", "\"eventId\":\"not-a-uuid\"");

        assertThatThrownBy(() -> parser.parseApproved(json))
                .isInstanceOf(InvalidEventException.class);
    }

    @Test
    void eventTypeIsReadFromAnyEvent() {
        // The listener reads only eventType first; other fields do not matter here
        assertThat(parser.readEventType("{\"eventType\":\"ApplicationSubmitted\",\"anything\":1}"))
                .isEqualTo("ApplicationSubmitted");
    }

    @Test
    void missingEventTypeIsRejected() {
        assertThatThrownBy(() -> parser.readEventType("{\"applicationId\":\"x\"}"))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventType");
    }
}
