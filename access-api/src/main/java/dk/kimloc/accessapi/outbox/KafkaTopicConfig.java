package dk.kimloc.accessapi.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

// Creates the Kafka topic at startup if it does not exist yet
@Configuration
public class KafkaTopicConfig {

    // One place for the topic name, used by both producer and consumer
    public static final String ACCESS_EVENTS_TOPIC = "access.events";

    @Bean
    public NewTopic accessEventsTopic() {
        // 3 partitions allow 3 parallel consumers later; 1 replica because we have 1 broker
        return TopicBuilder.name(ACCESS_EVENTS_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
