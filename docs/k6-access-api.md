# K6 - Access API in Kubernetes

Reuse the existing K1 Java image (application sources unchanged through K5).
The manifest changes environment configuration only. No public ingress.

| Dependency | Address from API Pod |
|---|---|
| PostgreSQL | jdbc:postgresql://postgres:5432/healthhub |
| Kafka | kafka:9092 |
| Keycloak public keys | http://keycloak:8080/realms/health-hub/protocol/openid-connect/certs |
| Expected JWT issuer | http://127.0.0.1:8181/realms/health-hub |

Issuer is the JWT claim, not the address used to fetch keys. Existing
audience validation (access-api) stays in application.properties.
Flyway initializes the Kubernetes database independently of Compose.
The database password is read from the existing Secret.

## Deploy
From the repository root:

```powershell
minikube -p health-hub image ls
kubectl --context health-hub apply -f k8s/access-api.yaml
kubectl --context health-hub -n health-hub rollout status deployment/access-api --timeout=420s
kubectl --context health-hub -n health-hub get pods
```

If the local image is missing, rebuild/load it:

```powershell
docker build -t health-hub/access-api:k1 ./access-api
minikube -p health-hub image load health-hub/access-api:k1
```

## Local access

In a separate terminal:

```powershell
kubectl --context health-hub -n health-hub port-forward --address 127.0.0.1 svc/access-api 8081:8080
```

Then in another terminal:

```powershell
Invoke-RestMethod -Uri 'http://127.0.0.1:8081/actuator/health' -TimeoutSec 15
kubectl --context health-hub -n health-hub logs deployment/access-api --tail=80
```

Expected health UP, Flyway migrations, Kafka topic and consumer startup.
Health alone does not establish JWT or Kafka end-to-end correctness.
K7 will run HTTP tests against Kubernetes endpoints and verify the outbox
and Kafka event. Keycloak claim and persistence tests remain open.
The single replica and Recreate strategy reduce concurrent outbox publishers,
but do not guarantee exactly-once delivery. Readiness uses aggregate health;
no liveness probe is added in this step. HTTP, plaintext Kafka, lab credentials
and the PostgreSQL bootstrap superuser are not production security.

References:
- https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html
- https://docs.spring.io/spring-boot/reference/features/external-config.html
