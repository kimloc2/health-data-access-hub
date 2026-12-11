# M3 - Portal backend contract (approved design; implementation in stages)

## Goal
Replace the local dataset catalogue and session receipt with live, authorized
data. Enable the officer to review and decide applications. No real health data.

## API

| Method and path | Role | Behaviour |
|---|---|---|
| GET /datasets | researcher, case_officer | Read dataset metadata only |
| POST /applications | researcher | Submit dataset, purpose and requested access period |
| GET /applications | researcher | Read only applications owned by JWT sub |
| GET /applications/queue | case_officer | Read submitted cases for review |
| POST /applications/{id}/decision | case_officer | Approve or reject a submitted application |

GET /applications always means own applications, even with both roles.
GET /applications/queue is explicitly officer-only. The server enforces all
permissions independent of the UI.

## M3.1 - Database and time semantics
V2 adds period_from, period_to, decided_at and decision_reason to
access_application and introduces application_audit. V1 remains unchanged.
Use TIMESTAMPTZ and ISO-8601 timestamps with an explicit offset in the Java
contract (e.g. 2026-12-16T08:00:00Z). The requested access interval is
[start, end); start must precede end. Approval expiry must be after start
and no later than end. Rejection has no expiry. An approval does not mean
a workspace has been provisioned.

Existing submissions with both dates NULL remain readable and may be rejected,
but cannot be approved. No fabricated dates or deletion. The current V1 insert
continues to work during the schema-only milestone. M3 Java will require both
dates for all new submissions; older clients must be updated once M3.1-M3.7
pass. If a database contains inconsistent pre-existing decisions, V2 must fail
rather than invent missing audit information. Inspect and resolve before retry.

## M3.2-M3.6 - Backend
- Use explicit parameterized JdbcTemplate SQL and DTOs.
- Derive researcher and officer identity from validated JWT sub.
- An officer cannot decide their own application even with both roles.
- Read the application to distinguish unknown (404), self-decision (403),
  already decided (409), and invalid inputs (400). For an eligible request,
  execute conditional UPDATE ... WHERE id = ? AND status = 'SUBMITTED'
  (also include the self-decision guard). Zero updated rows means 409.
  Never rely on the earlier read alone to resolve concurrency.
- Record actor, time, decision, reason and application ID in application_audit.
  Write decision, audit and outbox event in one @Transactional operation.
  No Kafka send inside that transaction. Audit is authoritative locally; a
  future Audit service does not replace it.
- Publish ApplicationApproved or ApplicationRejected after commit via outbox.
  Include eventId, eventType, eventVersion, correlationId (application UUID),
  applicationId, datasetId and occurredAt. Add correlationId to newly submitted
  events, preserving legacy fields. Approval event also carries validUntil
  and period boundaries for Workspace. Never publish decision reason or tokens.
- Retain default-deny security. Approval alone is not an active access.
- Use deterministic ordering and a hard bounded list size initially; expose
  the limit explicitly. Full pagination is deferred.
- Audit table uniqueness enforces one decision record per application in M3.
  It is not tamper-proof; restricted database privileges and retention are
  later hardening work.

## M3.7 - Java test priority
1. Missing/invalid token -> 401.
2. Researcher attempting a decision -> 403.
3. Officer attempting to decide own application -> 403.
4. Unknown application -> 404.
5. Conditional update loses concurrent race / repeat decision -> 409.
6. Audit or outbox insert failure -> entire decision transaction rolls back.
7. Kafka down -> committed decision/audit and unpublished event remain;
   Kafka restored -> publisher delivers the event.
8. Period boundaries, required reason, status transitions, own-data isolation,
   queue access, successful decision and the existing T0-T7 behaviour.
   Update the old positive submission fixture to include valid period fields.
Use JUnit, MockMvc and actual PostgreSQL/Kafka Testcontainers where relevant.
Keep the existing PowerShell smoke script until equivalent Java coverage exists.
Do not claim mock JWT tests prove real token signature verification.
Full E2E and pagination are deferred, not discarded.

## Frontend gate
No new Angular API integration before M3.1-M3.7 are green.
Then replace static dataset catalogue, show real own applications and officer
queue, and add decision controls. Distinguish loading, empty and failed states.
Show active accesses only when workspace provision and validity can be verified.
No fake success, counts or history. Use TypeScript for frontend tests.

## M4 and later
Workspace is a separate service with its own PostgreSQL database, idempotent
consumption, outbox, retry/DLT and simulated workspace provisioning.
Catalog, centralized Audit and Ingestion are future services.
