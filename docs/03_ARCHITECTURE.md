# Architecture Design

## Style
- Spring Boot modular monolith for core business.
- Event-driven telemetry/analytics/AI path.
- PostgreSQL OLTP + ClickHouse OLAP.
- Python/FastAPI AI service.
- Multi-tenant from authorization and schema level.

## Diagrams
- `../diagrams/02_high_level_architecture.png`
- `../diagrams/03_event_data_pipeline.png`
- `../diagrams/05_deployment_topology.png`

## Bounded contexts
identity, organization, classroom, curriculum, questionbank, assessment, attempt, analytics-adapter, recommendation, reporting, subscription, notification, platform-admin.

## Architecture rule
Do not split a service merely to show microservices. Split only when runtime stack, scaling profile or ownership boundary justifies it.
