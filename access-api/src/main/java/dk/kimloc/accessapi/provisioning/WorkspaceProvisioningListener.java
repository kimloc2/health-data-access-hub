package dk.kimloc.accessapi.provisioning;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import dk.kimloc.accessapi.outbox.KafkaTopicConfig;

// Consumer of access events. In the walking skeleton it only logs the event.
// Later it moves to its own service and creates an analysis workspace
// when an application is approved (with retry, dead letter topic and idempotency).
@Component
public class WorkspaceProvisioningListener {

    // Logger for this class
    private static final Logger log = LoggerFactory.getLogger(WorkspaceProvisioningListener.class);

    // Spring calls this method for every message on the topic
    // (group id comes from spring.kafka.consumer.group-id)
    @KafkaListener(topics = KafkaTopicConfig.ACCESS_EVENTS_TOPIC)
    public void onAccessEvent(ConsumerRecord<String, String> record) {
        // Log where the message came from and what it contains (no health data in this event)
        log.info("Received event key={} partition={} offset={} payload={}",
                record.key(), record.partition(), record.offset(), record.value());
    }
}
