# Domain-event envelope and schema governance

## Sources of truth

- `contracts/asyncapi/domain-events.yaml`: transport-independent envelope schema.
- `contracts/schemas/events/event-catalog.yaml`: stable event names, domain owners, required payload fields and consumers.
- `contracts/schemas/events/payload-schemas.yaml`: machine-checkable payload schemas for every catalogued event.

The three files must change together. `pnpm validate:events` compiles every schema, validates generated examples, checks required fields and confirms a one-to-one mapping between catalog and payload schemas. CI runs the same check on every branch and pull request; pull requests also compare the contract to their base commit.

## Envelope semantics

| Field | Rule |
|---|---|
| `eventId` | UUID generated once for the logical event; retries preserve it. Consumers deduplicate by this ID. |
| `eventType` | Stable lowercase dotted name listed in the catalog. |
| `schemaVersion` | Positive integer matching the catalog/payload registry version used to serialize the event. Current version: `1`. |
| `tenantId` | Non-empty tenant/workspace identifier; never infer it from a consumer's request context. |
| `aggregateId` | Non-empty identifier of the aggregate that produced the event. Partition/order by aggregate where needed. |
| `occurredAt` | RFC 3339 timestamp when the business transition happened, in UTC. |
| `receivedAt` | RFC 3339 timestamp when the event reached the ingestion boundary, in UTC; not a substitute for `occurredAt`. |
| `correlationId` | Non-empty ID shared by the end-to-end operation/request. |
| `causationId` | Direct parent `eventId`, or explicit `null` for a root event. It is always present. |
| `producer` | Non-empty service/module identifier. |
| `payload` | Object validated against the schema for `eventType` and `schemaVersion`. |

`studentId` and `attemptId` are optional correlation dimensions; omit them when irrelevant. Do not put secrets or unnecessary personal data in event payloads. Domain events describe facts that happened, not commands to another service.

## Compatibility and evolution

1. All events currently use registry/schema version `1`. A contract change increments both catalog and payload-registry versions; the producer stamps the matching `schemaVersion`. Update consumers to accept both old and new versions during rollout, and retain old schemas/readers while old events can be replayed.
2. A new event type or optional payload field is additive. Existing payload fields keep their name, meaning and type. Payload schemas allow unknown fields so older readers can ignore additive fields.
3. Removing or renaming an event/field, making an optional field required, changing a field constraint/type, or adding an envelope field is breaking. Do not mutate the existing event contract. Introduce a new event type or a separately retained versioned contract, migrate consumers, and retire the old version only after retention/replay obligations end.
4. CI compares a PR against its base commit. It rejects incompatible in-place changes and requires a version increase when envelope or payload schemas change. The first PR introducing the registry has no earlier registry to compare; subsequent PRs are checked automatically.
5. If a payload field is not yet semantically fixed, `{}` means presence is checked but value type is intentionally unconstrained. Tightening it later is breaking; settle its shape with consumers before publishing real events.

The registry version currently advances as a unit for all event types. This is deliberately simple for the initial contract. If independent per-event version histories become necessary, add explicit versioned schemas and a migration plan before changing this convention.

## Adding or changing an event

1. Agree on the business fact, aggregate owner, consumers and data classification.
2. Add the event to the catalog, then add an equally named payload schema with matching required fields. Give fields concrete JSON Schema types/formats where known.
3. For a new event or compatible schema addition, increment the catalog and registry versions together. For a breaking change, use a new event name or implement parallel versioned schemas; never silently reuse an old contract.
4. Run `pnpm validate:events` and `pnpm format:check`, update producer/consumer tests and include an example event in the PR description.
5. Review ordering, retry, deduplication and privacy implications. Event delivery is at least once; consumers must not rely on arrival order unless the aggregate policy explicitly guarantees it.

## Example

```json
{
  "eventId": "123e4567-e89b-42d3-a456-426614174000",
  "eventType": "attempt.started",
  "schemaVersion": 1,
  "tenantId": "tenant-42",
  "aggregateId": "attempt-7",
  "studentId": "student-3",
  "attemptId": "attempt-7",
  "occurredAt": "2026-09-19T10:00:00Z",
  "receivedAt": "2026-09-19T10:00:01Z",
  "correlationId": "request-91",
  "causationId": null,
  "producer": "core-service.attempt",
  "payload": {
    "attemptId": "attempt-7",
    "studentId": "student-3",
    "assessmentId": "assessment-5",
    "startedAt": "2026-09-19T10:00:00Z"
  }
}
```
