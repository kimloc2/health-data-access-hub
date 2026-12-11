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
- Coordinate with Workspace service: remove old logging-only consumer at
  integration and use a distinct M4 consumer group.
- Keep unexpected database failures as 500; known conditional update conflict is 409.
- No merge until shared event contracts and real end-to-end flow are verified.
