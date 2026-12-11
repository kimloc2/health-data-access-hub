# Health Data Access Hub

[![CI](https://github.com/kimloc2/health-data-access-hub/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/kimloc2/health-data-access-hub/actions/workflows/ci.yml)

## Purpose

A small reference implementation of how a national health data hub can handle
**access to health data for research**: a researcher applies for access to a
dataset, a case officer approves it, and an analysis workspace is provisioned.
The current walking skeleton implements application submission, OAuth2/OIDC,
transactional outbox publishing and a logging consumer. Approval and workspace
provisioning are planned, not yet implemented.

It is a learning and portfolio project. All data is fictive.
Local demo services bind to loopback only; demo credentials and plaintext
connections are not suitable for production. Run Docker Compose again after
configuration changes to recreate affected containers.

## Architecture (walking skeleton)

```mermaid
flowchart LR
    R[Researcher] -- token --> K[Keycloak]
    R -- POST /applications + JWT --> A[access-api<br/>Spring Boot]
    A -- application + outbox<br/>one transaction --> P[(PostgreSQL)]
    A -- outbox publisher --> T[[Kafka: access.events]]
    T --> L[Workspace provisioning listener]
```

## Tech stack

- Java 21, Spring Boot (Web, Security, OAuth2 Resource Server, JDBC, Kafka, Actuator, Validation)
- Keycloak (OIDC identity provider, realm roles)
- PostgreSQL with Flyway migrations
- Apache Kafka (KRaft) with a transactional outbox
- Docker Compose

## Key design decisions

- **Transactional outbox**: the application row and its event are saved in one
  database transaction, so an event is never lost when Kafka is down.
- **Least privilege**: only the `researcher` role can submit applications;
  unlisted API endpoints are denied.
  The researcher id is taken from the token, never from the request body.
- **JWT validation**: signature, issuer, audience and expiry are checked.

## Run locally

```powershell
docker compose up -d
cd access-api
.\mvnw.cmd spring-boot:run
```

In a second terminal:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\test-skeleton.ps1
```

The HTTP test script exits with code 1 if any assertion fails and checks
that unlisted endpoints and malformed tokens are rejected. Kafka delivery
and consumer processing still require separate verification.

## CI/CD

- **CI** (`.github/workflows/ci.yml`): every push and pull request builds and tests
  access-api (unit and integration tests), workspace-service (Testcontainers) and the
  Angular portal in parallel. JUnit reports are kept as artifacts when a job fails.
- **Release** (`.github/workflows/release.yml`): a tag such as `v0.1.0` runs the full CI
  again, then publishes versioned Docker images to GitHub Container Registry
  (`ghcr.io/kimloc2/health-hub-<service>`) and creates a GitHub Release with notes.
  Tags with a suffix (for example `v0.1.0-rc.1`) are marked as pre-release.
- **Dependabot** (`.github/dependabot.yml`): weekly update pull requests for
  GitHub Actions, Maven, npm and Docker base images; each one is checked by CI.

## Next steps

- Approval flow with separation of duties and an audit log
- Workspace provisioning in its own service with retry, dead letter topic and idempotency
- Correlation id through all layers
- Kafka secured with SASL/OAUTHBEARER
