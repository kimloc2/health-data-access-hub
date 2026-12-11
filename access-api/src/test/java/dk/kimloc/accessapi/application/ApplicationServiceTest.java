package dk.kimloc.accessapi.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Unit tests cover the decision rules without starting any infrastructure.
class ApplicationServiceTest {

    private JdbcTemplate jdbc;
    private ApplicationService service;
    private UUID applicationId;
    private OffsetDateTime periodFrom;
    private OffsetDateTime periodTo;

    @BeforeEach
    void prepare() {
        jdbc = mock(JdbcTemplate.class);
        service = new ApplicationService(jdbc);
        applicationId = UUID.randomUUID();
        periodFrom = OffsetDateTime.now().plusDays(1);
        periodTo = periodFrom.plusDays(10);
    }

    private ApplicationDetails application(String owner, String status) {
        return new ApplicationDetails(applicationId, "LAB-2025", owner, "Test purpose",
                status, periodFrom, periodTo, null, periodFrom.minusDays(1), null, null);
    }

    private DecisionRequest approval() {
        return new DecisionRequest(DecisionRequest.Decision.APPROVED, "Approved", periodTo);
    }

    @SuppressWarnings("unchecked")
    private void existing(ApplicationDetails details) {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(applicationId)))
                .thenReturn(List.of(details));
    }

    @Test
    void ownDecisionReturns403() {
        existing(application("officer", "SUBMITTED"));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", approval()));
        assertEquals(403, error.getStatusCode().value());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void missingApplicationReturns404() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", approval()));
        assertEquals(404, error.getStatusCode().value());
    }

    @Test
    void previouslyDecidedReturns409() {
        existing(application("researcher", "APPROVED"));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", approval()));
        assertEquals(409, error.getStatusCode().value());
    }

    @Test
    void lostConditionalUpdateReturns409() {
        existing(application("researcher", "SUBMITTED"));
        when(jdbc.update(startsWith("UPDATE access_application"),
                any(), any(), any(), any(), any(), eq(applicationId), eq("officer"))).thenReturn(0);
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", approval()));
        assertEquals(409, error.getStatusCode().value());
    }

    @Test
    void expiryBeyondRequestedPeriodReturns400() {
        existing(application("researcher", "SUBMITTED"));
        var request = new DecisionRequest(DecisionRequest.Decision.APPROVED,
                "Approved", periodTo.plusDays(1));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", request));
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void rejectionWithExpiryReturns400() {
        existing(application("researcher", "SUBMITTED"));
        var request = new DecisionRequest(DecisionRequest.Decision.REJECTED, "Rejected", periodTo);
        var error = assertThrows(ResponseStatusException.class,
                () -> service.decide(applicationId, "officer", request));
        assertEquals(400, error.getStatusCode().value());
    }
}
