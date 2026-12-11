# M3 verification status

M3.2-M3.6 source and initial M3.7 unit/MVC tests are committed but not compiled or executed.
M3.1 migration is not verified. Do not start frontend integration yet.

## Run on a machine with Java 21 and Maven Wrapper

From access-api:
```powershell
.\mvnw.cmd "-Dtest=ApplicationServiceTest,ApplicationSecurityTest,OutboxPublisherTest" test
```

These tests do not require a live broker or database. They do not prove rollback,
migration correctness, real JWT verification, or recovery after a real Kafka outage.
The existing context test still uses the local infrastructure.

## Remaining
- Verify V1-to-V2 migration and constraints in isolated PostgreSQL.
- Add actual PostgreSQL rollback and concurrent update integration tests.
- Verify actual Kafka outage and recovery; simulated send failure is only a unit test.
- Refresh the existing smoke script for required period fields and the changed T6 endpoint.
- Test real Keycloak tokens, own-data isolation and both decision outcomes.
- Build a new image and verify Kubernetes before frontend integration.
- Keep the existing logging-only consumer until coordinating M4 cutover;
  Workspace must use a distinct group. Remove the old consumer during integration.
- Unexpected database integrity errors remain 500, not blanket 409.
  Conditional update conflicts are explicitly 409.
