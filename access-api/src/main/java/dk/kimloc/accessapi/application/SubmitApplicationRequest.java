package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// All new requests must include an explicit requested access interval.
public record SubmitApplicationRequest(
        @NotBlank @Size(max = 50) String datasetId,
        @NotBlank @Size(max = 1000) String purpose,
        @NotNull OffsetDateTime periodFrom,
        @NotNull OffsetDateTime periodTo) {
}
