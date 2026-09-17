# DevOps / MLOps / Operations

## Environments
local -> test -> staging -> production/demo.

## CI/CD
lint -> unit -> integration -> frontend -> AI tests -> build images -> deploy staging -> E2E/smoke -> manual gate.

## Observability
OpenTelemetry + Prometheus + Grafana + Loki. Track API latency/error, DB pool, Kafka lag, events/sec, AI inference latency and analytics latency.

## MLOps
MLflow experiment tracking/model registry; offline evaluation gate; model version in inference/audit.

## Delivery
Docker Compose is mandatory reproducible environment. k3s/Kubernetes manifests are optional scale demonstration, not a requirement for every local run.
