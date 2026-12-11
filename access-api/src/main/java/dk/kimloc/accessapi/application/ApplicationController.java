package dk.kimloc.accessapi.application;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// HTTP endpoints delegate business rules and database transactions to the service.
@RestController
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping("/applications")
    public ResponseEntity<ApplicationResponse> submit(
            @Valid @RequestBody SubmitApplicationRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        // The authenticated subject is the only trusted source of actor identity.
        UUID applicationId = applicationService.submit(subject(jwt), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApplicationResponse(applicationId, "SUBMITTED"));
    }

    @GetMapping("/applications")
    public ApplicationList ownApplications(@AuthenticationPrincipal Jwt jwt) {
        return applicationService.ownApplications(subject(jwt));
    }

    @GetMapping("/applications/queue")
    public ApplicationList queue(@AuthenticationPrincipal Jwt jwt) {
        return applicationService.queue(subject(jwt));
    }

    @PostMapping("/applications/{id}/decision")
    public ApplicationResponse decide(@PathVariable UUID id,
            @Valid @RequestBody DecisionRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return applicationService.decide(id, subject(jwt), request);
    }

    private String subject(Jwt jwt) {
        // Reject tokens without a usable subject rather than relying on database errors.
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()
                || jwt.getSubject().length() > 100) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token subject");
        }
        return jwt.getSubject();
    }
}
