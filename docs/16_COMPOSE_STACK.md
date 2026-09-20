# Complete local Docker Compose stack

`infrastructure/compose.yaml` includes one owning Compose file per service. PostgreSQL is always enabled for `make dev`; all other infrastructure is opt-in. This is a **local-only** stack: unsecured Redis/Kafka/ClickHouse/OpenSearch listeners are bound to `127.0.0.1`, and OpenSearch's security plugin is disabled. Do not reuse these files as production deployment manifests.

The Compose project name is `teachmate` (Docker Compose requires lowercase project names), so new containers and volumes use a `teachmate-`/`teachmate_` prefix. Earlier local runs used the implicit project name `infrastructure`; their named volumes are **not deleted or automatically migrated** when the project name changes. If you need data from an earlier local PostgreSQL volume, back it up and restore it into the new project's volume deliberately before removing the old volume.

Run `make bootstrap` once to create ignored `.env` credentials, then `make stack` to start all profiles with health checks. `make stack-down` stops containers but retains named volumes. To start one profile, for example Redis, run:

```bash
docker compose --env-file .env -f infrastructure/compose.yaml --profile cache up -d --wait
```

| Profile | Service | Local endpoint | Health signal |
|---|---|---|---|
| default | PostgreSQL 17.10 | `localhost:${POSTGRES_PORT:-5432}` | `pg_isready` |
| `cache` | Redis 7.4 | `localhost:${REDIS_PORT:-6379}` | `redis-cli ping` |
| `events` | Kafka 4.1 (single-node KRaft) | `localhost:${KAFKA_PORT:-19092}` | broker API probe |
| `analytics` | ClickHouse 25.8 | HTTP `localhost:${CLICKHOUSE_HTTP_PORT:-8123}`, native `localhost:${CLICKHOUSE_NATIVE_PORT:-9000}` | `SELECT 1` |
| `objects` | MinIO | API `localhost:${MINIO_API_PORT:-9001}`, console `localhost:${MINIO_CONSOLE_PORT:-9002}` | live endpoint |
| `search` | OpenSearch 3.2 | `localhost:${OPENSEARCH_PORT:-9200}` | cluster health API |
| `observability` | Prometheus, Grafana, Jaeger | `localhost:9090`, `localhost:3000`, `localhost:16686` by default | ready/health APIs |

Inside the Compose network, use service DNS names: `postgres:5432`, `redis:6379`, `kafka:19092`, `clickhouse:8123`, `minio:9000`, `opensearch:9200`, `prometheus:9090`, `grafana:3000`, and `jaeger:4318`. Kafka advertises a separate host listener on port `KAFKA_PORT`. If you change that port, update `.env` **before** creating a Kafka data volume; do not assume an existing KRaft volume can be migrated by changing only the listener setting.

The `observability` profile pre-provisions Grafana with Prometheus and Jaeger data sources. Prometheus scrapes itself and Jaeger's own metrics. Core-service `/actuator/prometheus` remains authenticated by Spring Security; the local profile intentionally does **not** bypass that protection to make scrapes appear green. Add an authenticated scraper or an internal management endpoint when the security model is implemented. To send core-service traces to local Jaeger, set `OTLP_TRACING_ENABLED=true` and `OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:${OTLP_HTTP_PORT:-4318}` in `.env`, then restart the backend. Jaeger's in-memory traces disappear on restart.

Grafana reads the initial admin password only when its data volume is first created. If you keep that volume, changing `GRAFANA_ADMIN_PASSWORD` in `.env` alone will not rotate the existing account; change it through Grafana's admin workflow instead. Keep `.env` out of Git and do not print its passwords in diagnostics.

All images use explicit version tags. Data services use named volumes; `down` does not delete them. Never use `down -v` on a volume that may contain useful data. The full stack requires substantially more RAM than PostgreSQL alone (plan for at least 8 GB available to Docker, especially for Kafka and OpenSearch). Start profiles selectively on smaller machines. OpenSearch on Linux may additionally require the host's `vm.max_map_count` setting; check the OpenSearch startup log if its health check remains unhealthy.

The single-node Kafka container runs as root **only in this local Compose profile** because a fresh Docker named volume is root-owned and the upstream image's non-root user cannot initialize KRaft metadata there. Do not transfer this setting to production; use a provisioned volume with the correct ownership and a non-root runtime instead.

MinIO's community project stopped publishing the security-fix container to its original registry, so the local profile uses a version-pinned community rebuild from `ghcr.io/coollabsio/minio`. Treat this as a local-development dependency only; review the image provenance and choose a supported object-store distribution before production deployment.

CI runs `docker compose config --quiet` for both the default and every profile. A successful config check validates references and Compose syntax, not image availability or runtime health. For a runtime check, run `make stack` on a machine with sufficient resources and inspect `docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile analytics --profile objects --profile search --profile observability ps`; every selected service should show `healthy`.

References: [Docker Compose include](https://docs.docker.com/compose/how-tos/multiple-compose-files/include/), [Docker Compose profiles](https://docs.docker.com/reference/compose-file/profiles/), [Apache Kafka single-node Compose example](https://github.com/apache/kafka/blob/trunk/docker/examples/docker-compose-files/single-node/plaintext/docker-compose.yml), [OpenSearch Docker guide](https://docs.opensearch.org/latest/install-and-configure/install-opensearch/docker/), [Jaeger all-in-one](https://www.jaegertracing.io/docs/1.76/deployment/).
