package dk.kimloc.accessapi.application;

import java.util.UUID;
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
}
