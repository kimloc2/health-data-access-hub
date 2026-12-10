# Optional Kafka GUI

Run from the repository root:

```powershell
kubectl --context health-hub apply -f k8s/kafka-ui.yaml
kubectl --context health-hub -n health-hub rollout status deployment/kafka-ui --timeout=300s
kubectl --context health-hub -n health-hub port-forward --address 127.0.0.1 svc/kafka-ui 8090:8080
```

Open http://localhost:8090, select health-hub, Topics, k4-test, Messages. Keep the port-forward terminal open. Ctrl+C closes the browser connection, not the deployment.

The UI is configured read-only and uses internal Kafka DNS. No public ingress is created. This is a local fictitious-data lab, not a production security boundary: broker ACLs and authenticated UI access are not configured. The TCP readiness probe checks the HTTP socket only; verify the broker and topic in the browser.

Kubernetes Dashboard: `minikube -p health-hub dashboard`. Use a separate terminal and choose the health-hub namespace.

References:
- https://minikube.sigs.k8s.io/docs/commands/dashboard/
- https://ui.docs.kafbat.io/configuration/misc-configuration-properties
