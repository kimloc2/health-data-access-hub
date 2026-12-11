package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// The officer supplies a decision and reason, never an actor identity.
public record DecisionRequest(
        @NotNull Decision decision,
        @NotBlank @Size(max = 1000) String reason,
        OffsetDateTime validUntil) {

    public enum Decision {
        APPROVED, REJECTED
    }
}
