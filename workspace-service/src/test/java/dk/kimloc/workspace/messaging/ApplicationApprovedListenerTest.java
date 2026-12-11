package dk.kimloc.workspace.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import dk.kimloc.workspace.TestEvents;
import dk.kimloc.workspace.event.EventParser;
import dk.kimloc.workspace.event.InvalidEventException;
import dk.kimloc.workspace.workspace.ProvisioningOutcome;
import dk.kimloc.workspace.workspace.WorkspaceService;
import tools.jackson.databind.json.JsonMapper;

// Unit tests: only ApplicationApproved may start provisioning (T5). No Spring, no Kafka.
class ApplicationApprovedListenerTest {

    // Fake service: we only check whether it is called
    private final WorkspaceService workspaceService = mock(WorkspaceService.class);
    // Real parser, so the listener's filtering is tested with real JSON
    private final ApplicationApprovedListener listener =
            new ApplicationApprovedListener(new EventParser(JsonMapper.builder().build()), workspaceService);

    // Wraps a JSON text in a Kafka record, as Kafka would deliver it
    private ConsumerRecord<String, String> record(String json) {
        return new ConsumerRecord<>(KafkaConfig.ACCESS_EVENTS_TOPIC, 0, 0L, "some-key", json);
    }

    @Test
    void approvalStartsProvisioning() {
        when(workspaceService.process(any())).thenReturn(ProvisioningOutcome.CREATED);

        listener.onAccessEvent(record(TestEvents.toJson(TestEvents.validApproval())));

        verify(workspaceService, times(1)).process(any());
    }

    @Test
    void submittedIsIgnored() {
        listener.onAccessEvent(record("{\"eventType\":\"ApplicationSubmitted\",\"applicationId\":\"a\"}"));

        verify(workspaceService, never()).process(any());
    }

    @Test
    void rejectedIsIgnored() {
        listener.onAccessEvent(record("{\"eventType\":\"ApplicationRejected\",\"eventVersion\":1}"));

        verify(workspaceService, never()).process(any());
    }

    @Test
    void ownWorkspaceReadyIsIgnoredSoNoEventLoop() {
        listener.onAccessEvent(record("{\"eventType\":\"WorkspaceReady\",\"eventVersion\":1}"));

        verify(workspaceService, never()).process(any());
    }

    @Test
    void invalidApprovalIsAPermanentError() {
        // Approval without most fields: must fail as permanent error (-> DLT), never reach the service
        assertThatThrownBy(() -> listener.onAccessEvent(record("{\"eventType\":\"ApplicationApproved\"}")))
                .isInstanceOf(InvalidEventException.class);

        verify(workspaceService, never()).process(any());
    }
}
