package dk.kimloc.accessapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

// Marks this as a Spring Boot application: Spring scans this package and sub-packages
@SpringBootApplication
// Turns on @Scheduled methods (used by the outbox publisher)
@EnableScheduling
public class AccessApiApplication {

    // Entry point: starts the embedded web server and all Spring components
    public static void main(String[] args) {
        SpringApplication.run(AccessApiApplication.class, args);
    }
}
