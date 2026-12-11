# M4.0 - Workspace Service: design

Status: **Proposed** (awaiting review by the Application Service owner and approval by Kim).
Base commit: `047cb19`. Branch: `m4-workspace-service`. Owned folder: `workspace-service/`.

## Purpose

When a research application is approved, create a **simulated** analysis workspace for the
researcher, exactly once, and announce it with a `WorkspaceReady` event.
No real secure processing environment is created and no health data is copied.

## 1. Architecture

```mermaid
flowchart LR
    A[access-api<br/>Application Service] -- outbox --> T1[[Kafka<br/>access.events]]
    T1 -- group: workspace-service --> W[workspace-service]
    W -- one transaction --> DB[(workspace_db)]
    W -- outbox --> T2[[Kafka<br/>workspace.events]]
    T1 -. permanent error .-> DLT[[access.events.workspace-service.DLT]]
```

Decisions:

| Decision | Choice | Why |
|---|---|---|
| Input topic | `access.events` (existing) | Application Service already publishes there, key = applicationId |
| Output topic | `workspace.events` (new) | Each service owns the topic it writes to. The service never reads its own topic, so no event loop is possible |
| Consumer group | `workspace-service` | New group, independent offsets from any other consumer |
| Dead letter topic | `access.events.workspace-service.DLT` | One DLT per consumer, so other future consumers of `access.events` are not mixed in |
| Database | `workspace_db` with its own user `workspace_app` in the existing PostgreSQL instance | Database per service without an extra PostgreSQL pod (RAM on the laptop) |
| Data access | `JdbcTemplate`, visible SQL | Same style as access-api, no JPA |
| REST API | None in M4, only Actuator health | YAGNI: no screen needs it yet. See open question Q2 |
| Local port | 8082 | Avoids clashes with access-api (8080/8081) |

## 2. File structure

```text
workspace-service/
  pom.xml, mvnw, mvnw.cmd, .mvn/          Maven Wrapper (Spring Boot 4.2, Java 21)
  Dockerfile                              Multi-stage build, non-root user
  src/main/java/dk/kimloc/workspace/
    WorkspaceServiceApplication.java      Starts Spring Boot, enables scheduling
    event/
      ApplicationApprovedEvent.java       Input contract (record)
      WorkspaceReadyEvent.java            Output contract (record)
      EventParser.java                    JSON -> record, field and rule validation
      InvalidEventException.java          Permanent error -> DLT, never retried
    workspace/
      WorkspaceService.java               Business logic, one @Transactional method
      ProvisioningOutcome.java            Enum: CREATED, DUPLICATE_EVENT, DUPLICATE_APPLICATION, EXPIRED_ON_ARRIVAL
      WorkspaceRepository.java            SQL for workspace
      ProcessedEventRepository.java       SQL for processed_event (idempotency)
    messaging/
      ApplicationApprovedListener.java    @KafkaListener, filters on eventType
      KafkaConfig.java                    Topics, retry, DLT routing
    outbox/
      OutboxRepository.java               SQL for outbox_event
      OutboxPublisher.java                Publishes pending events to workspace.events
  src/main/resources/
    application.properties
    db/migration/V1__workspace_schema.sql
  src/test/java/dk/kimloc/workspace/
    EventParserTest.java                  Unit
    WorkspaceServiceTest.java             Unit (Mockito)
    WorkspaceServiceIT.java               Testcontainers PostgreSQL
    WorkspaceKafkaIT.java                 Testcontainers PostgreSQL + Kafka
k8s/workspace-service.yaml               New file, existing manifests untouched
docs/m4-workspace-service.md             Run, test and troubleshooting guide
```

## 3. Data model (workspace_db)

```mermaid
erDiagram
    WORKSPACE {
        uuid id PK
        uuid application_id UK "one workspace per application"
        varchar dataset_id "NOT NULL"
        varchar status "PROVISIONED or EXPIRED"
        timestamptz period_from "NOT NULL"
        timestamptz period_to "NOT NULL"
        timestamptz valid_until "NOT NULL"
        varchar correlation_id "NOT NULL"
        uuid source_event_id "NOT NULL"
        timestamptz created_at "NOT NULL"
    }
    PROCESSED_EVENT {
        uuid event_id PK
        varchar event_type "NOT NULL"
        varchar outcome "NOT NULL"
        timestamptz processed_at "NOT NULL"
    }
    OUTBOX_EVENT {
        uuid id PK
        varchar event_type "NOT NULL"
        uuid aggregate_id "NOT NULL (applicationId)"
        jsonb payload "NOT NULL"
        timestamptz created_at "NOT NULL"
        timestamptz published_at "NULL until sent"
    }
```

Rules in the database (defense in depth, mirrored in Java):

- `CHECK (period_from < period_to)`
- `CHECK (valid_until > period_from AND valid_until <= period_to)`
- `UNIQUE (application_id)`: a new eventId for the same application never creates a second workspace
- `processed_event.event_id` primary key: the same event is never processed twice
- No foreign key to access-api tables: they live in another database. The link is logical (applicationId)

**Access window.** Access is active only when `period_from <= now < valid_until` and status is
`PROVISIONED`. It is computed at read time, so no scheduler is needed in M4. A nightly job that sets
`EXPIRED` is a later step.

## 4. Event contract (version 1, frozen after approval)

Message key = `applicationId`. All timestamps ISO-8601 UTC. Unknown extra fields are ignored.

**Input `ApplicationApproved`** (published by access-api):

```json
{
  "eventId": "uuid",
  "eventType": "ApplicationApproved",
  "eventVersion": 1,
  "correlationId": "uuid",
  "applicationId": "uuid",
  "datasetId": "LAB-2025",
  "periodFrom": "2026-12-16T08:00:00Z",
  "periodTo": "2027-01-16T08:00:00Z",
  "validUntil": "2027-01-10T08:00:00Z",
  "occurredAt": "2026-12-11T09:00:00Z"
}
```

Validation (failure = permanent error -> DLT): all fields present, `eventVersion == 1`,
`periodFrom < periodTo`, `periodFrom < validUntil <= periodTo`.

**Output `WorkspaceReady`** (published by workspace-service to `workspace.events`):

```json
{
  "eventId": "new uuid",
  "eventType": "WorkspaceReady",
  "eventVersion": 1,
  "correlationId": "same as input",
  "applicationId": "uuid",
  "workspaceId": "uuid",
  "datasetId": "LAB-2025",
  "periodFrom": "2026-12-16T08:00:00Z",
  "validUntil": "2027-01-10T08:00:00Z",
  "occurredAt": "2026-12-11T09:01:00Z"
}
```

`periodFrom` is added to the output so a consumer never shows access before it starts.
No tokens, passwords, researcher ids or decision reasons are published.

Other event types on `access.events` (`ApplicationSubmitted`, `ApplicationRejected`, unknown types)
are **ignored**: offset committed, nothing stored, not sent to the DLT.

## 5. Transaction strategy

```mermaid
sequenceDiagram
    participant K as Kafka (access.events)
    participant L as Listener
    participant S as WorkspaceService
    participant D as workspace_db
    K->>L: ApplicationApproved
    L->>S: process(event)
    S->>D: BEGIN
    S->>D: INSERT processed_event ON CONFLICT DO NOTHING
    alt 0 rows (same eventId seen before)
        S->>D: COMMIT (no-op)
    else new event
        S->>D: INSERT workspace ON CONFLICT (application_id) DO NOTHING
        alt 0 rows (application already has a workspace)
            S->>D: COMMIT (outcome DUPLICATE_APPLICATION)
        else created
            S->>D: INSERT outbox_event (WorkspaceReady)
            S->>D: COMMIT
        end
    end
    L-->>K: commit offset (only after DB commit)
```

- One `@Transactional` method writes processed_event, workspace and outbox row together, or nothing.
- Concurrency: two threads with the same event both try the primary key insert; PostgreSQL makes
  the second wait and then insert 0 rows. No application-level locks.
- Offset commit: `AckMode.RECORD`; the listener returns only after the DB commit, then the offset is committed.
- Crash after DB commit but before offset commit: Kafka redelivers, `processed_event` turns it into a no-op.
- Expired on arrival (`validUntil <= now`): workspace stored with status `EXPIRED`, outcome
  `EXPIRED_ON_ARRIVAL`, **no** `WorkspaceReady` event, so no active access is ever announced.
- Guarantee: at-least-once delivery with idempotent processing. Not exactly-once. No Kafka transactions.
- Outbox publisher: like access-api, plus `FOR UPDATE SKIP LOCKED` so a second replica would not publish the same row.

## 6. Retry and DLT strategy

Spring Kafka `DefaultErrorHandler` + `DeadLetterPublishingRecoverer`.

| Error | Type | Handling |
|---|---|---|
| Invalid JSON, missing field, rule broken, unknown `eventVersion` | Permanent | **No retry**, straight to DLT (`InvalidEventException` is marked not-retryable) |
| Database down or timeout | Temporary | Exponential backoff 1 s -> 30 s, 6 attempts (about 1 minute), then DLT |
| Kafka down when publishing WorkspaceReady | Temporary | Not a listener error: row stays in outbox and the publisher retries every 2 s |
| Kafka down when writing to DLT | Temporary | Offset not committed, the record is retried |

DLT records keep Spring's exception headers (class, message, original topic, partition, offset).
Logs contain eventId, correlationId and applicationId only, never payload values beyond ids.
Replay from the DLT is a manual, documented step in M4 (copy back to `access.events`).

## 7. Test plan

| # | Test | Level | Priority |
|---|---|---|---|
| T1 | Valid ApplicationApproved -> one workspace + one outbox row | IT (PostgreSQL) | Must |
| T2 | Same eventId twice -> still one workspace, one outbox row | IT | Must |
| T3 | Same applicationId, new eventId -> no extra workspace | IT | Must |
| T4 | Two threads, same event -> one workspace | IT | Must |
| T5 | ApplicationSubmitted / ApplicationRejected / WorkspaceReady -> ignored | Unit (listener) | Must |
| T6 | Invalid period or validUntil > periodTo -> InvalidEventException | Unit (parser) | Must |
| T7 | Unknown eventVersion / missing field / bad JSON -> InvalidEventException | Unit (parser) | Must |
| T8 | Outbox insert fails -> workspace and processed_event rolled back | IT | Must |
| T9 | validUntil in the past -> EXPIRED, no WorkspaceReady | IT | Must |
| T10 | Kafka down while publishing -> row stays unpublished; Kafka back -> published | IT (Kafka) | Should |
| T11 | Permanent invalid event -> lands on DLT, consumer keeps going | IT (Kafka) | Should |
| T12 | End-to-end: event on access.events -> WorkspaceReady on workspace.events | IT (Kafka) | Should |
| T13 | Redelivery after commit (simulated) -> no duplicate | IT | Covered by T2 |

Unit tests need nothing running. Integration tests use Testcontainers, never the Kubernetes lab.

## 8. Delivery plan

| Milestone | Content | Target |
|---|---|---|
| M4.1 | Maven project, Actuator, starts locally | Fri |
| M4.2 | Flyway V1, workspace_db setup guide | Fri |
| M4.3-M4.5 | Parser, service, listener, outbox + T1-T9 | Sat |
| M4.6 | Retry + DLT + T10-T12 | Sun |
| M4.8 | Dockerfile + k8s/workspace-service.yaml | Sun |
| M4.9 | Docs, PR to integration branch | Mon |

**Minimum for Wednesday:** M4.1-M4.5 with T1-T9 green. DLT and Kubernetes follow if time allows.

## 9. Risks and points to agree

1. **Old listener in access-api.** `WorkspaceProvisioningListener` (group `workspace-provisioner`) only logs today. It must be removed in M3 so there is one clear consumer. *Owner: Application Service.*
2. **Contract freeze.** access-api must publish exactly the input contract above, including `periodFrom`, `periodTo`, `validUntil` and `eventVersion`. Changes after approval require a new `eventVersion`.
3. **Transient errors can end in the DLT** after about one minute. That keeps the partition moving, but needs the documented replay step. Alternative: retry forever and block the partition. Proposal: keep the limit for the demo.
4. **Spring Boot 4 uses Jackson 3** (`tools.jackson` packages). The service uses the Boot-provided `JsonMapper` and no custom Jackson setup.
5. **One-time database setup** (`CREATE DATABASE workspace_db`, user `workspace_app`, secret `workspace-db-auth`) is a manual step on the PostgreSQL superuser, documented with exact commands.
6. **Build verification.** The design is written without a local build; every milestone is verified by running `mvnw test` on Kim's machine before it is called done.

## Open questions

- **Q1** Should `WorkspaceReady` go to `workspace.events` (proposed) or back to `access.events`?
- **Q2** Should the portal show workspace status in M4? If yes: either access-api consumes `WorkspaceReady`, or workspace-service gets a secured read endpoint (then `researcherSub` is needed for ownership checks).
