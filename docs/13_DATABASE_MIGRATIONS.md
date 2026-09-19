# PostgreSQL and Flyway baseline

The core service uses PostgreSQL for transactional data. Flyway is the only tool allowed to create or alter shared database objects; Hibernate runs with `ddl-auto: validate` and must never update the schema. The first migration creates bounded-context schemas, not speculative business tables. Each feature introduces its own tables and constraints in later migrations.

## Logical schema ownership

| PostgreSQL schema | Owning bounded context |
|---|---|
| `public` | Flyway history only (`flyway_schema_history`) |
| `platform` | Shared infrastructure, including Spring Modulith event-publication tables; no business aggregates |
| `identity` | Identity and authentication |
| `organization` | Organization, tenant and membership |
| `classroom` | Classes and enrollment |
| `curriculum` | Curriculum and concepts |
| `questionbank` | Questions, packs and provenance |
| `assessment` | Assessment authoring and assignment |
| `attempt` | Exam attempts, answers and scoring |

These names are logical module boundaries, not per-tenant PostgreSQL schemas. Tenant-owned rows must carry a tenant identifier and be checked by application authorization and repository queries; schemas alone do not provide tenant isolation. Future bounded contexts add their own schema through a new Flyway migration when their first table is needed.

Each module owns writes to its schema. Another module must use an application port, event or approved read projection rather than directly querying or writing another schema's tables. Avoid cross-schema foreign keys unless the owning teams explicitly agree on lifecycle and migration coupling. Put indexes, constraints, views and seed/reference data in the owning schema's migration.

## Migration rules

1. Place versioned SQL in `apps/core-service/src/main/resources/db/migration/` using `V<integer>__<description>.sql`, for example `V2__create_organization_tenants.sql`. Versions are globally ordered for the single core-service database, even when migrations touch different schemas. Coordinate version numbers before merging concurrent PRs.
2. Qualify object names (`organization.tenants`, not `tenants`). Use PostgreSQL types and explicit `NOT NULL`, keys, indexes and check constraints. Store timestamps as `timestamptz` in UTC semantics; use `uuid` for identifiers where the domain model calls for UUIDs.
3. Never edit, rename or delete an applied versioned migration. Add a new forward migration instead. Flyway checksums protect the history; do not use `repair` or `baseline` as a routine way to bypass a failure.
4. Prefer expand–migrate–contract changes when deployments may overlap. Add nullable/new columns first, backfill safely, switch readers/writers, and remove old columns only after consumers have migrated. Large backfills belong in controlled operational steps, not a startup-blocking migration.
5. Do not put production secrets, personal data or environment-specific values in migrations. Rollbacks are forward fixes plus backup/restore plans, not automatic destructive `clean` on shared databases.
6. Migration PRs include a PostgreSQL/Testcontainers test for new objects and behavior. `spring.flyway.validate-on-migrate` and `validate-migration-naming` remain enabled. `baseline-on-migrate` stays disabled so an unexpected non-empty database is not silently adopted.

## Local database

Docker/OrbStack must be running. From the repository root:

```bash
cp .env.example .env
cp apps/core-service/src/main/resources/application-local.example.yaml apps/core-service/src/main/resources/application-local.yaml
make dev-infra
make backend
```

`infrastructure/compose.yaml` only includes `infrastructure/postgres/compose.yaml`; the PostgreSQL service and volume are owned by that inner file. Compose starts PostgreSQL 17 on `127.0.0.1:5432`, database/user `teachmate`; `make backend` uses the `local` profile and applies Flyway migrations on startup. Set a unique non-empty `POSTGRES_PASSWORD` in the ignored `.env` file before starting Compose, then export the same variable in the shell that starts Maven. The PostgreSQL service reads `.env` through Compose `env_file`; Maven does not read it automatically. Never commit `application-local.yaml` or `.env`; commit only their examples. If you customize `POSTGRES_DB`/`POSTGRES_USER`, set matching `DB_URL`/`DB_USERNAME` for Maven.

`make down` stops the container but preserves the named volume. Do not delete the volume merely to fix a migration conflict; inspect the error and create a forward migration. For an isolated throwaway run, use `TestTeachMateApplication`/`spring-boot:test-run`, which obtains a PostgreSQL 17 Testcontainer instead of Compose.

## Test and CI database

`@ServiceConnection` supplies the PostgreSQL Testcontainer JDBC connection to Spring Boot tests. The `test` profile does not contain a hard-coded URL or password, so tests cannot accidentally target the local or production database. `DatabaseMigrationTests` checks schema creation, Flyway history, validation and a second no-op migration run. CI runs Maven `verify` with Docker available. A local test failure saying no valid Docker environment means the engine is unavailable, not that the migration passed.

```bash
cd apps/core-service
./mvnw test
```

No application profile enables Flyway `clean`. Never point local/test credentials at a shared database.
