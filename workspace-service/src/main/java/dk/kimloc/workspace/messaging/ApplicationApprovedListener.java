package dk.kimloc.workspace.messaging;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import dk.kimloc.workspace.event.ApplicationApprovedEvent;
import dk.kimloc.workspace.event.EventParser;
import dk.kimloc.workspace.workspace.ProvisioningOutcome;
import dk.kimloc.workspace.workspace.WorkspaceService;

// Listens to access.events and starts provisioning for ApplicationApproved only.
// Group id comes from spring.kafka.consumer.group-id (workspace-service).
@Component
public class ApplicationApprovedListener {

    private static final Logger log = LoggerFactory.getLogger(ApplicationApprovedListener.class);

    private final EventParser eventParser;
    private final WorkspaceService workspaceService;

    public ApplicationApprovedListener(EventParser eventParser, WorkspaceService workspaceService) {
        this.eventParser = eventParser;
        this.workspaceService = workspaceService;
    }

    // Spring calls this for every record. If it throws, the error handler retries or sends to the DLT.
    // If it returns normally, the offset is committed (ack-mode=record), i.e. after our DB commit.
    @KafkaListener(topics = KafkaConfig.ACCESS_EVENTS_TOPIC)
    public void onAccessEvent(ConsumerRecord<String, String> record) {

        // Step 1: which kind of event is this?
        String eventType = eventParser.readEventType(record.value());

        // Step 2: ApplicationSubmitted, ApplicationRejected and others are not for us: skip them
        if (!EventParser.APPLICATION_APPROVED.equals(eventType)) {
            log.debug("Ignoring eventType={} at partition={} offset={}", eventType, record.partition(), record.offset());
            return;
        }

        // Step 3: read and validate the full approval (invalid -> permanent error -> DLT)
        ApplicationApprovedEvent event = eventParser.parseApproved(record.value());

        // Step 4: create the workspace in one database transaction
        ProvisioningOutcome outcome = workspaceService.process(event);

        // Log ids only, never payload content
        log.info("Handled ApplicationApproved eventId={} correlationId={} applicationId={} outcome={}",
                event.eventId(), event.correlationId(), event.applicationId(), outcome);
    }
}
