# M3 verification status

Source, unit tests and integration tests are committed; none of the new M3
code has been compiled or executed yet. No green status is claimed.
Keep Angular integration gated on M3.1-M3.7 verification.

## Run without Docker (from access-api)

```powershell
.\mvnw.cmd "-Dtest=ApplicationServiceTest,ApplicationSecurityTest,OutboxPublisherTest" test
```

These tests check business rules, HTTP role rules, and simulated synchronous
and asynchronous Kafka send failures. Mock JWTs do not verify signatures.

## Run with Docker (from access-api)

```powershell
.\mvnw.cmd "-Dtest=ApplicationDatabaseIT" test
```

The tests start disposable PostgreSQL 17 and, for the broker-outage test,
Apache Kafka 4.1 containers. They never use the demo database or cluster.
The V1-to-V2 migration and legacy row are checked during setup. Test methods
exercise approval, rejection, ownership isolation, constraints, real rollback,
concurrent decisions, and actual broker pause/recovery with a real consumer.
The real broker test may need adjustments for Docker environments where
container pause is not available. No test result is claimed before execution.

## Fixed in review
- Synchronous Kafka exceptions are handled; the event stays pending.
- Outbox ordering now includes event ID as a tie-breaker. Single replica only.
- Legacy PowerShell smoke fixtures T5 and T6 match the new API.
- Kafka error logs omit the exception message and event payload.

## Remaining
- Compile all M3 code and execute tests; investigate failures.
- Verify real Keycloak tokens and role conversion, including invalid issuer,
  audience and expiry, using the existing realm.
- Add remaining HTTP success/validation cases.
- Build a new versioned M3 image; do not reuse k1.
- Verify deployment and update Angular only after backend test gate passes.
- Old logging-only access-api consumer removed. Workspace Service owns
  provisioning with its independent consumer group. Verify after integration.
- Keep unexpected database failures as 500; known conditional update conflict is 409.
- Merge into the integration branch for CI; do not merge to main or release
  until the shared event contract and real end-to-end flow are verified.

## CI handoff

The M3 branch adds Maven Failsafe, so the standard `mvn verify` lifecycle
includes ApplicationDatabaseIT. Running only `mvn test` omits this class.
After integrating M3, the access-api CI job must run `bash mvnw -B verify`
with Docker available and existing Compose prerequisites for the legacy
context test. CI/workflow ownership remains with the release branch maintainer.
The Angular job currently compiles the portal; this is not a frontend test suite.

Additional MockMvc tests cover a rejected bearer token (mock decoder), actual
realm role mapping, authenticated subject ownership with dual roles, missing
period, officer submit denial and successful HTTP rejection. Real issuer,
audience and cryptographic verification remain a separate check.

Workspace ApplicationApproved version 1 input was compared with the M3
producer: field names, UUIDs, version, correlation ID and UTC timestamps match
by static inspection. This is not a running integration test.
