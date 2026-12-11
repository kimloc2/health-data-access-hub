# F1 - Angular researcher portal

## Scope
Angular 21 / TypeScript, plain CSS and official Keycloak JS adapter.
Local development first; no additional backend endpoints or Kubernetes resources.
Only POST /applications and GET /actuator/health exist. The two displayed
datasets mirror Flyway seed data, not a live catalogue API. No approval or application history is simulated. The receipt is returned by
Spring Boot. The researcher has a My Applications section for the current
session receipt only, and an unavailable active-access metric. An officer role
opens a separate planned-review screen without simulated rows or actions.
Operational health is in a collapsed footer section.

## Run locally
Use Node.js 22.12+ (22.x) or 24.x and npm. Angular 21 uses TypeScript 5.9.
Keep existing localhost port forwards for Keycloak (8181) and Java (8081) open.
From repository root:

```powershell
cd frontend
npm install
npm run build
npm start
```

Open http://127.0.0.1:4200/ (not localhost). The CLI proxy forwards only
/applications (the exact path) and /actuator/health to Java
without adding permissive backend CORS. This is a dev proxy, not a production
deployment. npm install generates package-lock.json; commit it after the first
successful build and then use npm ci.

## Configure existing Keycloak realm
In the local Admin Console select health-hub, Clients, Import client.
Import keycloak/hub-portal-client.json, then save. Do not overwrite an existing
client without review. If the import UI is unavailable, create an OpenID Connect
public client hub-portal and set standard flow on, direct grants and implicit
flow off, exact redirect URI and web origin above, PKCE S256, and add an audience
mapper for access-api (access token only). The versioned realm includes the new
client for future fresh setups. Existing realms are skipped by startup import;
do not delete the realm or database. No client secret in the browser.

## Manual acceptance checks
1. Open portal, expand Technical Status in the footer and check API UP.
   Verify two demo datasets and disabled submit while signed out.
2. Log in using existing researcher1 test account via Keycloak (not Angular).
3. Select LAB-2025, enter a fictitious purpose, submit once.
4. Expect HTTP 201 and a real receipt with id and SUBMITTED.
5. Check access_application and outbox_event in DBeaver, then access.events
   in Kafbat UI, using the receipt id to correlate. Do not copy tokens to logs.
6. Log out, log in with officer1; the officer screen must be shown without
   a submission form or fabricated pending applications. Java security must
   independently reject forbidden requests; automated Java tests remain open.
7. Refresh/relogin as needed; tokens are in memory, not persisted in web storage.

No automatic POST retry, because backend idempotency is not implemented.
No production deployment, Angular automated tests, Java K7 tests, or
end-to-end verification is claimed by this commit.

References:
- https://angular.dev/reference/versions
- https://angular.dev/tools/cli/serve
- https://www.keycloak.org/securing-apps/javascript-adapter

## Next milestone
See [M3 portal backend contract](m3-portal-backend.md) for planned endpoints,
role checks and acceptance criteria. These endpoints are not implemented in F1.
