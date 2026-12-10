# Build stage: use the same Maven version as the project's wrapper.
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /build
RUN apt-get update && apt-get install -y --no-install-recommends curl unzip && rm -rf /var/lib/apt/lists/*
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
# Integration tests need external services; run them separately, not during image packaging.
RUN sh ./mvnw -B -DskipTests package

# Runtime stage: keep build tools out of the application image.
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin app
COPY --from=build /build/target/access-api-0.0.1-SNAPSHOT.jar /app/access-api.jar
# Listen inside the container; Kubernetes controls external access.
ENV SERVER_ADDRESS=0.0.0.0
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/access-api.jar"]
