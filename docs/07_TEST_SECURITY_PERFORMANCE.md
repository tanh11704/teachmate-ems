# Test / Security / Performance Plan

## Test pyramid
- Unit: JUnit/Mockito, pytest.
- Integration: Testcontainers.
- Frontend: Vitest.
- E2E: Playwright.
- Performance: k6.
- Contract: OpenAPI/Event schema tests.

## Critical security tests
- Tenant isolation / IDOR.
- RBAC.
- Idempotent submit.
- Rate limiting.
- Input/file validation.
- Audit trail.

## Performance scenarios
- Concurrent CBT users.
- Telemetry event batching.
- Submit spike at exam end.
- AI inference throughput.
- Teacher analytics query latency.

Targets in planning documents are not claimed results until benchmarked.
