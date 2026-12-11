# M3 - Portal backend contract (planned)

## Goal
Replace the local dataset catalogue and session receipt with live, authorized
data. Enable the officer to review and decide applications. Keep the existing
POST /applications contract intact. No real health data.

## Proposed API

| Method and path | Role | Behaviour |
|---|---|---|
| GET /datasets | researcher, case_officer | Read dataset metadata only |
| GET /applications | researcher | Read only applications owned by JWT sub |
| GET /applications?status=SUBMITTED | case_officer | Read submitted cases for review |
| POST /applications/{id}/decision | case_officer | Approve or reject a submitted application; record decision |

For users with both roles, define the GET /applications view explicitly before
implementation; do not silently broaden a researcher's access. F1 selects the
officer view for a dual-role user and does not expose a submit form there.
The server must enforce all permissions, independent of the UI.

## Data and invariants
- Read actual records from dataset and access_application.
- Return only necessary fields; do not expose patient data, tokens, or secrets.
- Derive the researcher and officer identity from validated JWT sub, never from
  caller-supplied identity. Filter researcher queries by sub in SQL.
- An officer cannot decide their own application even if assigned both roles.
- An application can only transition from SUBMITTED to APPROVED or REJECTED.
  Use an atomic conditional update or appropriate locking to prevent double decisions.
- Record actor, time, decision, reason and relevant application ID in an audit
  record; write the decision and outbox event in the same transaction.
- Define access validity and actual provisioning before counting active accesses.
  An approval alone is not evidence that a workspace has been provisioned.
- Define a bounded list response (pagination, stable order) and error responses
  before connecting Angular. Existing default-deny rules remain in place.

## Java acceptance tests
- GET datasets returns actual seeded records for authorized users.
- Missing/invalid token -> 401; forbidden role -> 403.
- Researcher A cannot read Researcher B's applications; no identity query override.
- Officer can review submitted applications; a researcher cannot decide.
- Self-approval and repeated/concurrent decisions are rejected.
- Successful decision persists status, audit and outbox atomically.
- Verify with real Keycloak tokens and PostgreSQL/Kafka integration tests;
  MockMvc tests alone do not prove cryptographic token validation.

## Angular acceptance
- Researcher sees actual dataset list and own persisted applications after reload.
- Distinguish loading, empty and failed API responses.
- Show actual status SUBMITTED, APPROVED, REJECTED with understandable labels.
- Officer sees actual pending applications, can inspect details and approve/reject.
- No fake counts, no fake success, no frontend-only authorization.
- Active accesses stay unavailable until provisioning and validity are implemented.
- Test Angular components in TypeScript, backend in Java.

This is a proposed contract, not implemented functionality. Resolve the dual-role
policy, audit schema, decision payload, pagination and access validity in M3.
