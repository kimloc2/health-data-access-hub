# Health Data Access Hub

## Purpose

A small reference implementation of how a national health data hub can handle
**access to health data for research**: a researcher applies for access to a
dataset, a case officer approves it, and an analysis workspace is provisioned.
Every step is secured with OAuth2/OIDC and published as events on Kafka.

It is a learning and portfolio project. All data is fictive.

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
- **Least privilege**: only the `researcher` role can submit applications.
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

## Next steps

- Approval flow with separation of duties and an audit log
- Workspace provisioning in its own service with retry, dead letter topic and idempotency
- Correlation id through all layers, CI with GitHub Actions
- Kafka secured with SASL/OAUTHBEARER
