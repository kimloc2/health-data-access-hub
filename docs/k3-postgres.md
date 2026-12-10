# K3 — PostgreSQL in Kubernetes

Use the existing Minikube cluster and namespace. This database starts empty; the Compose database is not migrated or modified. Flyway will create the application schema when the API starts.

Run once from the repository root in PowerShell:

```powershell
kubectl --context health-hub -n health-hub get secret postgres-auth
# If NotFound, create a local secret. Do not commit the password.
$databasePassword = [Guid]::NewGuid().ToString("N")
kubectl --context health-hub -n health-hub create secret generic postgres-auth --from-literal="password=$databasePassword"
Remove-Variable databasePassword
```

If the Secret already exists, skip creation. Changing a Secret does not rotate the password of an existing PostgreSQL data directory.

```powershell
kubectl --context health-hub apply -f k8s/postgres.yaml
kubectl --context health-hub -n health-hub rollout status statefulset/postgres --timeout=300s
kubectl --context health-hub -n health-hub get pods,pvc,svc
kubectl --context health-hub -n health-hub exec postgres-0 -- psql -U healthhub -d healthhub -c "SELECT current_database();"
```

Acceptance: postgres-0 is Ready, data-postgres-0 is Bound, and the query returns healthhub. This checks local database availability, not application authentication or persistence across a restart. Those tests are separate.

The StatefulSet gives the database a stable identity and persistent claim. The headless Service provides internal DNS. The default Minikube storage class is used. A PVC on a single local node is not a backup or HA. The default image entrypoint initializes the demo database role with superuser privileges; production requires separate least-privilege application and migration roles. Kubernetes Secrets are not automatically encrypted at rest. The random local password is not in Git; production needs a managed secret lifecycle. No external port is opened.

The image tag is mutable; digest pinning, backup and recovery, TLS and production hardening are outside K3.
