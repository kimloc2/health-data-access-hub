package dk.kimloc.workspace.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

import dk.kimloc.workspace.event.InvalidEventException;

// Kafka topics plus the retry and dead letter strategy
@Configuration
public class KafkaConfig {

    // Input: events from access-api
    public static final String ACCESS_EVENTS_TOPIC = "access.events";
    // Output: events owned by this service (never read by it, so no event loop)
    public static final String WORKSPACE_EVENTS_TOPIC = "workspace.events";
    // Dead letter topic for records this service could not handle
    public static final String DEAD_LETTER_TOPIC = "access.events.workspace-service.DLT";

    // Same definition as in access-api (3 partitions); existing topics are left as they are
    @Bean
    public NewTopic accessEventsTopic() {
        return TopicBuilder.name(ACCESS_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }

    // Our own output topic, same partition count so ordering per application is kept
    @Bean
    public NewTopic workspaceEventsTopic() {
        return TopicBuilder.name(WORKSPACE_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }

    // One partition is enough for the dead letters
    @Bean
    public NewTopic deadLetterTopic() {
        return TopicBuilder.name(DEAD_LETTER_TOPIC).partitions(1).replicas(1).build();
    }

    // Spring Boot uses this error handler for every @KafkaListener
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        // When retries are used up (or the error is permanent): send the record to our DLT.
        // Partition -1 lets Kafka choose. Spring adds headers with the error and the original position.
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> new TopicPartition(DEAD_LETTER_TOPIC, -1));

        // Temporary errors (e.g. database down): wait 1, 2, 4, 8, 16, 30 seconds between tries
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(6);
        backOff.setInitialInterval(1000L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(30000L);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);

        // Permanent errors are never retried: they go straight to the DLT
        errorHandler.addNotRetryableExceptions(InvalidEventException.class);
        return errorHandler;
    }
}
