# DevOps / MLOps / Operations

## Múi giờ hệ thống

Múi giờ mặc định là `Asia/Ho_Chi_Minh` (UTC+7), cấu hình qua `SYSTEM_TIME_ZONE`.

- JVM dùng timezone này làm mặc định và Jackson dùng cho các kiểu ngày giờ có múi giờ.
- Hibernate và mọi kết nối Hikari chạy `SET TIME ZONE` khi mở connection.
- PostgreSQL container nhận cả `TZ`, `PGTZ` và server option `timezone`.
- Các cột thời điểm vẫn dùng `TIMESTAMPTZ`/`Instant`: PostgreSQL lưu một thời điểm tuyệt đối, nhưng session database hiển thị và diễn giải theo UTC+7.

Kiểm tra sau khi khởi động:

```bash
docker compose -f infrastructure/compose.yaml exec postgres \
  psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SHOW timezone; SELECT now();"
```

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
