package dk.kimloc.workspace.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// The two fields every event on access.events has in common.
// We read these first to decide whether the event is for us, before reading the rest.
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(String eventType, Integer eventVersion) {
}
