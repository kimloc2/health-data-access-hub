package dk.kimloc.accessapi.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The JSON body a researcher sends, e.g. {"datasetId": "LAB-2025", "purpose": "..."}
// A record is an immutable data class: fields, constructor and getters are generated
public record SubmitApplicationRequest(

        // Must be present and not empty
        @NotBlank
        @Size(max = 50)
        String datasetId,

        // Must be present, not empty and at most 1000 characters
        @NotBlank
        @Size(max = 1000)
        String purpose) {
}
