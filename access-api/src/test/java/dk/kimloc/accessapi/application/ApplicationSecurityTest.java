package dk.kimloc.accessapi.application;

import java.util.UUID;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.BadJwtException;
import dk.kimloc.accessapi.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Exercise the real security filter chain with test JWT authentication.
@WebMvcTest(ApplicationController.class)
@Import(SecurityConfig.class)
class ApplicationSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean ApplicationService service;
    @MockitoBean JwtDecoder jwtDecoder;

    private final UUID id = UUID.randomUUID();
    private final String body = """
            {"decision":"REJECTED","reason":"Test rejection"}
            """;

    @Test
    void missingTokenReturns401() throws Exception {
        mvc.perform(post("/applications/{id}/decision", id)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void researcherCannotDecide() throws Exception {
        mvc.perform(post("/applications/{id}/decision", id)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_researcher")))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void officerReceivesService403ForOwnApplication() throws Exception {
        when(service.decide(eq(id), eq("officer"), any(DecisionRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
        mvc.perform(post("/applications/{id}/decision", id)
                .with(jwt().jwt(token -> token.subject("officer"))
                    .authorities(new SimpleGrantedAuthority("ROLE_case_officer")))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void researcherCannotReadQueue() throws Exception {
        mvc.perform(get("/applications/queue")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_researcher"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void unknownEndpointRemainsDenied() throws Exception {
        mvc.perform(get("/not-allowed")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_researcher"))))
                .andExpect(status().isForbidden());
    }
    private final String validSubmission = """
            {"datasetId":"LAB-2025","purpose":"Research test",
             "periodFrom":"2030-01-01T08:00:00Z","periodTo":"2030-02-01T08:00:00Z"}
            """;

    @Test
    void malformedBearerTokenReturns401() throws Exception {
        // Exercise the bearer authentication filter; the decoder rejects this token.
        when(jwtDecoder.decode("invalid-token")).thenThrow(new BadJwtException("Invalid JWT"));
        mvc.perform(post("/applications").header("Authorization", "Bearer invalid-token")
                .contentType(MediaType.APPLICATION_JSON).content(validSubmission))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void researcherCanSubmitUsingRealmRole() throws Exception {
        // Use the real Keycloak role converter instead of injecting Spring authorities.
        Jwt decoded = Jwt.withTokenValue("researcher-token")
                .header("alg", "RS256").subject("researcher-a")
                .claim("realm_access", Map.of("roles", List.of("researcher"))).build();
        when(jwtDecoder.decode("researcher-token")).thenReturn(decoded);
        when(service.submit(eq("researcher-a"), any(SubmitApplicationRequest.class))).thenReturn(id);
        mvc.perform(post("/applications").header("Authorization", "Bearer researcher-token")
                .contentType(MediaType.APPLICATION_JSON).content(validSubmission))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
        verify(service).submit(eq("researcher-a"), any(SubmitApplicationRequest.class));
    }

    @Test
    void missingPeriodReturns400BeforeServiceCall() throws Exception {
        mvc.perform(post("/applications")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_researcher")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"datasetId\":\"LAB-2025\",\"purpose\":\"Research\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void officerCannotSubmitWithoutResearcherRole() throws Exception {
        mvc.perform(post("/applications")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_case_officer")))
                .contentType(MediaType.APPLICATION_JSON).content(validSubmission))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void dualRoleOwnListUsesAuthenticatedSubject() throws Exception {
        when(service.ownApplications("researcher-a"))
                .thenReturn(new ApplicationList(List.of(), 100, false));
        // A caller-supplied identity cannot replace the JWT subject.
        mvc.perform(get("/applications").param("researcherSub", "someone-else")
                .with(jwt().jwt(token -> token.subject("researcher-a"))
                    .authorities(new SimpleGrantedAuthority("ROLE_researcher"),
                                 new SimpleGrantedAuthority("ROLE_case_officer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limit").value(100));
        verify(service).ownApplications("researcher-a");
        verifyNoMoreInteractions(service);
    }

    @Test
    void officerCanRejectApplication() throws Exception {
        when(service.decide(eq(id), eq("officer"), any(DecisionRequest.class)))
                .thenReturn(new ApplicationResponse(id, "REJECTED"));
        mvc.perform(post("/applications/{id}/decision", id)
                .with(jwt().jwt(token -> token.subject("officer"))
                    .authorities(new SimpleGrantedAuthority("ROLE_case_officer")))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }
}
