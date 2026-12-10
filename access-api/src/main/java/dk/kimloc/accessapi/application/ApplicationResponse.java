package dk.kimloc.accessapi.application;

import java.util.UUID;

// The JSON the API returns after a submit, e.g. {"id": "...", "status": "SUBMITTED"}
public record ApplicationResponse(UUID id, String status) {
}
