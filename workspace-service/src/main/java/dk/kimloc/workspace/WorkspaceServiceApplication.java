package dk.kimloc.workspace;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

// Spring Boot application: scans this package and all sub-packages
@SpringBootApplication
// Turns on @Scheduled methods (used by the outbox publisher)
@EnableScheduling
public class WorkspaceServiceApplication {

    // Entry point: starts the web server (health endpoint), Kafka listener and scheduler
    public static void main(String[] args) {
        SpringApplication.run(WorkspaceServiceApplication.class, args);
    }
}
