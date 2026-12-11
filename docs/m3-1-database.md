# M3.1 - Database migration

## Scope
Schema only. No Java controller, Angular, Kafka or deployment changes.
V2 is compatible with the existing V1 submission code while period columns
are nullable. The next Java stages enforce the new request contract.

## Review and apply safely
Use the existing healthhub connection in DBeaver. Check before migration:

```sql
SELECT status, count(*) FROM public.access_application GROUP BY status;
SELECT version, success FROM public.flyway_schema_history ORDER BY installed_rank;
```

If there are already decided applications, inspect their decision data before
migration. V2 validates constraints; it must not silently overwrite old rows.
No need to delete the database. Back up any data that must be retained.

Apply V2 with Flyway through a new application image during the next controlled
deployment (or an isolated Java integration test). Do not execute V2 by hand
against the application database, because Flyway must track the migration.
The existing K1 image does not contain V2. Merely switching Git branches does
not update Kubernetes. Do not deploy the old image expecting new columns.

## Verify after Flyway applies V2
In DBeaver refresh the public schema and run read-only checks:

```sql
SELECT version, description, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN ('access_application', 'application_audit')
ORDER BY table_name, ordinal_position;

SELECT conname, pg_get_constraintdef(oid)
FROM pg_constraint
WHERE conrelid IN (
    'public.access_application'::regclass,
    'public.application_audit'::regclass
)
ORDER BY conname;
```

Expected: V1 and V2 successful, four added columns, audit table, and period,
expiry, actor, reason, state and unique audit constraints.

## Acceptance tests (to be implemented in Java)
Use an isolated PostgreSQL Testcontainer. Verify V1-to-V2 migration preserves
existing submissions, a valid period is accepted, missing only one boundary
or reversed/equal bounds are rejected, expiry after period end is rejected,
expiry equal to period end is allowed, and approval without period is rejected.
Verify rejected applications have no expiry and duplicate audit rows fail.
Check no real data is changed by tests. These are pending, not passed.

## Limitations
Legacy rows may still have both period boundaries null. M3 Java requires them
on new submissions; an optional future migration can enforce NOT NULL after
legacy records are resolved. Database constraints complement, but do not replace,
the transaction and authorization logic in later stages. The audit table is not
immutable against privileged database users.

The audit schema stores only one terminal decision per application. Rejected
attempts (403), expiration and revocation are outside its scope; these require
separate security logging and/or a later audit migration. Never treat this
schema as a comprehensive security audit trail.
