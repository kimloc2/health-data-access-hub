# K4 — Kafka on Minikube

Deploy a separate Kafka 4.1.0 KRaft broker with persistent storage. The existing Compose broker and its data remain unchanged.

```powershell
kubectl --context health-hub apply -f k8s/kafka.yaml
kubectl --context health-hub -n health-hub rollout status statefulset/kafka --timeout=300s
kubectl --context health-hub -n health-hub get pods,pvc,svc
kubectl --context health-hub -n health-hub exec kafka-0 -- /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
```

Acceptance: kafka-0 Ready, data-kafka-0 Bound, topic command exits successfully. The access.events topic will be created by the existing Spring Kafka topic configuration when the API starts. A produce/consume and restart test are separate acceptance checks.

The headless Service supplies stable broker DNS, including during startup. The broker and controller share one node, with replication factor one. The local PVC is not a backup or HA. PLAINTEXT is used only for the fictitious-data lab, not a production security boundary. No host port is exposed. Authentication, TLS, authorization, backups and multi-broker operation are deferred.

References:
- https://kafka.apache.org/41/getting-started/docker/
- https://kubernetes.io/docs/concepts/workloads/controllers/statefulset/
- https://kubernetes.io/docs/concepts/services-networking/dns-pod-service/
