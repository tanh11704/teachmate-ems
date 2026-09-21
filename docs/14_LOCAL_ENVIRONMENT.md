# Reproducible local environment

## Prerequisites and one-command onboarding

Install JDK 21, Node.js 22 or newer, pnpm 10.17.1 (the version in `package.json`), Docker Engine with Compose v2, and Git. Start Docker before onboarding. From a fresh clone, run `make dev` at the repository root. The first run downloads Java and JavaScript dependencies, so it needs network access. The command:

1. Creates ignored `.env` from `.env.example` with cryptographically random PostgreSQL, MinIO, and Grafana passwords. Existing PostgreSQL values are preserved; missing MinIO/Grafana passwords are added to an existing `.env`. If an existing PostgreSQL password is blank, onboarding stops with an actionable error.
2. Creates ignored `application-local.yaml` from its example if absent.
3. Installs workspace dependencies from the committed `pnpm-lock.yaml` with `--frozen-lockfile`.
4. Starts PostgreSQL with Compose and waits for its health check.
5. Starts core-service and all three web apps in the foreground. `Ctrl+C` stops these app processes; PostgreSQL remains up for faster subsequent runs.

The local endpoints are core-service `http://localhost:8080`, teacher `http://localhost:5173`, student `http://localhost:5174`, and parent `http://localhost:5175`. `make down` stops PostgreSQL without deleting its named volume. `make setup` performs steps 1–4 only; `make backend` starts only the backend after bootstrap; `make dev-infra` starts only PostgreSQL. Run `make check` for formatting, contracts, lint, type-check, frontend unit tests and builds, and backend formatting, integration tests and package verification.

Optional infrastructure services and `make stack` are documented in [the full local Compose stack](16_COMPOSE_STACK.md). They are deliberately not started by `make dev`.

Neither `.env` nor `application-local.yaml` belongs in Git. The `VITE_` prefix exposes values to browser bundles: never put passwords or tokens in a `VITE_` variable. The app-specific `.env.local` files can override frontend settings and are also ignored. The local launcher reads the root `.env` and passes `VITE_API_BASE_URL` to Vite and database settings to Spring; it does not source shell commands from `.env`.

## Seed and migration strategy

The reproducible baseline is an **empty business database**. Flyway's versioned migrations create schemas and required infrastructure tables when core-service starts; no demo teachers, students, credentials, or personal data are created. This is intentional while domain tables and consent rules are still being designed. A fresh PostgreSQL volume plus the same migrations produces the same schema. Tests use isolated PostgreSQL Testcontainers instead of the local volume.

When a feature needs immutable reference data (for example curriculum taxonomy), add idempotent, non-secret data to a reviewed Flyway migration in the owning schema. When it needs demo users or sample attempts, add a separate, explicit, opt-in local-only seed command with stable identifiers and upserts; never run that command automatically or in production. Document provenance and cleanup for any sample data. Do not edit an applied migration to change seed content; add a new migration. See [database conventions](13_DATABASE_MIGRATIONS.md).

## Troubleshooting and clean-clone verification

- Check `java -version`, `node --version`, `pnpm --version`, `docker compose version`, and `docker info`. A missing Docker engine prevents PostgreSQL and Testcontainers from starting.
- If port `5432` is occupied, set `POSTGRES_PORT` in `.env` to a free local port (for example `55432`) and rerun `make dev`. Compose and the backend use the same setting. If `8080` or `5173`–`5175` is occupied, stop the conflicting process. The Compose port is bound to localhost only.
- If a previously created PostgreSQL volume used another password, restoring `.env` alone will not change that database's password. Rotate it inside PostgreSQL or use a new, isolated Compose project/volume; do not delete a volume containing valuable data.
- Verify startup by visiting the four local endpoints and running `make check`. For an isolated fresh-clone rehearsal, use a new clone in another directory with no copied `.env`, `application-local.yaml`, `node_modules`, or PostgreSQL volume, then run `make dev`. Do not call an existing working tree a clean-machine validation.
