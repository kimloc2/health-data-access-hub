package dk.kimloc.accessapi.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

// REST endpoints for access applications (HTTP in, JSON out)
@RestController
public class ApplicationController {

    // The service with the business logic
    private final ApplicationService applicationService;

    // Constructor injection: Spring passes in the service
    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    // POST /applications - a researcher applies for access to a dataset
    // @Valid checks the rules in SubmitApplicationRequest (400 if broken)
    // @AuthenticationPrincipal gives us the already validated JWT
    @PostMapping("/applications")
    public ResponseEntity<ApplicationResponse> submit(
            @Valid @RequestBody SubmitApplicationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        // Who is calling? Taken from the token, never from the request body (cannot be faked)
        String researcherSub = jwt.getSubject();

        // Save the application and its event
        UUID applicationId = applicationService.submit(researcherSub, request.datasetId(), request.purpose());

        // 201 Created with the new id
        ApplicationResponse body = new ApplicationResponse(applicationId, "SUBMITTED");
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }
}
