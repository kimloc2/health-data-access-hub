# K1 — Containerize the access API

Purpose: package the existing Java 21 Spring Boot application as a reproducible local container, without changing the existing Compose setup.

From the repository root:

```powershell
docker build -t health-hub/access-api:k1 ./access-api
docker image inspect health-hub/access-api:k1 --format '{{.Config.User}}'
minikube -p health-hub image load health-hub/access-api:k1
minikube -p health-hub image ls
```

Expected: image build succeeds, runtime user is `10001:10001`, and the image is present in the Minikube runtime.

Design decisions:
- Multi-stage build separates the JDK/Maven build environment from the runtime JRE.
- The runtime uses a non-root identity (least privilege).
- The Maven wrapper pins Maven; the base image tags pin the Java major and OS family. Tags are mutable; digest pinning and vulnerability scanning are future improvements.
- The build skips running integration tests because they require external services. Successful packaging is not a successful integration test.
- The container listens on its own network interface. Existing localhost database, Kafka and Keycloak settings must be overridden during deployment. Do not start it as a standalone application yet.
- No Kubernetes resource is created in this step. The existing Compose infrastructure is unchanged.

Acceptance: build and load the image, verify the runtime user, then deploy dependencies and run the existing HTTP and Kafka integration checks in later steps.
