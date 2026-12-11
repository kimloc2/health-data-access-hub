package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import java.util.UUID;

// Only application metadata; never return tokens or patient records.
public record ApplicationDetails(
        UUID id,
        String datasetId,
        String researcherSub,
        String purpose,
        String status,
        OffsetDateTime periodFrom,
        OffsetDateTime periodTo,
        OffsetDateTime validUntil,
        OffsetDateTime createdAt,
        OffsetDateTime decidedAt,
        String decisionReason) {
}
