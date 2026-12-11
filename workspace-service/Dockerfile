# Build stage: compile the service with the project's own Maven wrapper
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /build
# The wrapper needs curl and unzip to download Maven the first time
RUN apt-get update && apt-get install -y --no-install-recommends curl unzip && rm -rf /var/lib/apt/lists/*
# Copy build files first, then the source code
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
# Tests already ran in CI (they need Docker), so skip them while packaging the image
RUN sh ./mvnw -B -DskipTests package

# Runtime stage: only the Java runtime and the jar, no build tools
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
# Run as a dedicated non-root user (least privilege)
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin app
# Copy the packaged application from the build stage
COPY --from=build /build/target/workspace-service-0.0.1-SNAPSHOT.jar /app/workspace-service.jar
USER 10001:10001
# Port from application.properties (only Actuator health in M4)
EXPOSE 8082
# Start the service
ENTRYPOINT ["java", "-jar", "/app/workspace-service.jar"]
