# K5 - Keycloak in Kubernetes

Purpose: reuse the existing demo realm and prove identity and token issuance in Kubernetes, without changing Compose.

- Same Keycloak 26.4 image and realm as Compose.
- Dedicated PostgreSQL database and login role on the existing lab server; the existing PostgreSQL PVC stores the data.
- Random bootstrap admin and database passwords created locally, not committed.
- Stable issuer: http://127.0.0.1:8181/realms/health-hub (Compose remains on 8180).
- Internal Service keycloak:8080; management port 9000 is not exposed by the Service.

From the repo root, on Windows PowerShell:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\prepare-keycloak-k8s.ps1
kubectl --context health-hub apply -f k8s/keycloak.yaml
kubectl --context health-hub -n health-hub rollout status deployment/keycloak --timeout=600s
```

In a separate PowerShell tab (08-Keycloak-GUI):

```powershell
kubectl --context health-hub -n health-hub port-forward --address 127.0.0.1 svc/keycloak 8181:8080
```

Open http://127.0.0.1:8181. Check discovery without printing credentials:

```powershell
$metadata = Invoke-RestMethod 'http://127.0.0.1:8181/realms/health-hub/.well-known/openid-configuration'
$metadata.issuer
```

Expected: http://127.0.0.1:8181/realms/health-hub

Test the existing demo researcher password grant (local test only):

```powershell
$token = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8181/realms/health-hub/protocol/openid-connect/token' -Body @{grant_type='password'; client_id='hub-cli'; username='researcher1'; password='researcher1'} -TimeoutSec 15
if (-not $token.access_token) { throw 'No access token returned' }
Write-Host 'Researcher token received (not printed)'
Remove-Variable token
```

The same test for officer1 uses the existing fictional officer credentials. K6 must validate the public issuer and retrieve signing keys from internal Keycloak DNS; do not disable issuer verification. A separate public browser client with Authorization Code + PKCE is needed for Angular.

Realm import skips an existing realm. The setup script does not reset passwords or repair an existing inconsistent role/database. Do not delete the secret or database to troubleshoot; inspect first. The initial admin password can be retrieved locally from the Secret if needed; do not share it. The application bootstrap DB role is a lab superuser, so this is not full least-privilege separation. Kubernetes Secrets are not automatically encrypted at rest. HTTP, start-dev, direct password grants, known fictional test users, single replicas and the pinned image are lab choices, not a production security baseline. Image patching, TLS, backups and stricter database privileges remain future work.

Acceptance: Deployment ready; issuer matches; both demo users can get tokens; tokens and admin secrets are not printed; after a controlled Pod replacement the realm remains available. Runtime tests pending.

References:
- https://www.keycloak.org/server/containers
- https://www.keycloak.org/server/hostname
- https://www.keycloak.org/server/db
- https://www.keycloak.org/server/health
- https://www.keycloak.org/server/importExport
