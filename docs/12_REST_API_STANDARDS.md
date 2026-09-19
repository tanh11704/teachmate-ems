# REST API standards and error model

This document defines the shared contract for new HTTP endpoints. The source of truth for reusable parameters, schemas and responses is `contracts/openapi/openapi-skeleton.yaml`. It is an operation skeleton: feature teams must replace placeholder success responses with domain-specific request/response schemas before implementing an endpoint.

## Authentication and authorization

- Protected operations use `Authorization: Bearer <access-token>` through the global `BearerAuth` security requirement. Only explicitly public operations set `security: []`.
- A missing/invalid token yields `401`; a valid identity without permission yields `403`. Never return tenant-owned data from another tenant. If revealing existence would be unsafe, return `404`.
- Login and public teacher-discovery reads are the only public operation skeletons. A new public endpoint requires explicit review and `security: []` in OpenAPI.

## Resource and status conventions

- Paths use plural lowercase kebab-case nouns. Use HTTP methods according to their semantics: `GET` reads, `POST` creates/starts a command, `PUT` replaces a resource, `PATCH` partially updates and `DELETE` removes/archives according to domain policy.
- Successful reads/updates normally return `200`; synchronous creation `201` (with `Location` when a URI exists); accepted asynchronous work `202`; bodyless success `204`. Do not encode an error as HTTP 200.
- JSON requests and ordinary JSON responses use `application/json`. Errors use `application/problem+json`. Every response includes `X-Correlation-Id`.
- OpenAPI `operationId` is unique and stable because it may become a generated client method name.

## Pagination, filtering and sorting

- Collection endpoints use cursor pagination with `limit` (default 20, max 100) and optional opaque `cursor`. Response shape: `{ "items": [], "nextCursor": null, "hasMore": false }`. `nextCursor` is null when there is no next page.
- The server owns cursor encoding. Clients must not parse or modify it. The cursor is bound to the endpoint, filter set, sort order and tenant; an invalid/mismatched cursor returns `400 INVALID_CURSOR`.
- Define explicit filter parameters per collection, e.g. `q`, `subjectId` or `areaId`. Reject unsupported/invalid filters with `400`; do not accept arbitrary SQL-like filter expressions. Document each filter's type, range and whether it may be combined with others.
- Stable sort is required for pagination, with a unique ID tie-breaker. Expose only documented sort fields/directions; filters and sort must be applied before cursor paging. Do not promise an exact total count unless an endpoint explicitly provides it.

## Validation and error responses

Use one RFC 7807-style `Problem` shape for all HTTP errors. `type` is a stable URI identifying the problem category; `code` is a stable application code suitable for programmatic handling. `title` and `detail` are safe for display, must not expose secrets or stack traces, and may be localized later. `status` matches the HTTP status. `correlationId` matches the response header.

| Status | Use |
|---|---|
| `400` | Malformed JSON, invalid query/path/header syntax or cursor. |
| `401` | Authentication absent or invalid. |
| `403` | Authenticated but not authorized. |
| `404` | Resource not found or intentionally hidden. |
| `409` | State/version conflict or reuse of an idempotency key with a different request. |
| `422` | Well-formed request failing domain/field validation. |
| `429` | Rate limit; include `Retry-After` when known. |
| `500` | Unexpected server error; detail is generic, full diagnostics stay in logs. |

For `422`, include `errors` with `field` as a JSON Pointer (e.g. `/name`), a stable field `code`, and a safe `message`. Do not return rejected values for secrets or personal data. One request can contain multiple field errors; order is not a contract.

```json
{
  "type": "https://teachmate.example/problems/validation",
  "title": "Validation failed",
  "status": 422,
  "code": "VALIDATION_FAILED",
  "correlationId": "req-7d9f",
  "errors": [
    { "field": "/name", "code": "REQUIRED", "message": "Name is required" }
  ]
}
```

The example `type` URI illustrates the shape; choose the production URI before publishing actual endpoints. Do not create a new response envelope for individual features.

## Correlation IDs

Clients may send `X-Correlation-Id` (1–128 characters). The edge validates it; if absent it generates one. If malformed, it returns `400` with a newly generated correlation ID so the failure is traceable. Propagate the accepted ID through logs, events and downstream HTTP calls. Return the same ID in the header and problem body. Never treat a client-supplied correlation ID as an authentication or authorization credential.

## Idempotency

- Non-idempotent `POST` commands require `Idempotency-Key` (1–255 characters). The login operation is excluded; telemetry batches deduplicate by each event's `eventId`. `PUT` remains naturally idempotent for identical replacements.
- Scope the key by authenticated actor/tenant and operation; persist a hash of the normalized request body and the final status/body. A retry with the same key and body returns the original result without repeating side effects. Reuse with a different body returns `409 IDEMPOTENCY_KEY_CONFLICT`.
- Execute the business write and idempotency record atomically when possible. Concurrent requests with the same key must not both commit. Document retention per operation; clients must not rely on a key after its retention window.
- Do not log the raw key or request body when either may contain sensitive values.

## Versioning and contract review

- URI major version is `/api/v1`. `info.version` tracks the contract release and is not a substitute for the URI major. Compatible additive fields/endpoints remain in v1; removing/renaming fields, changing meaning/types or making optional fields required needs a new major URI or a documented migration period.
- Consumers must ignore unknown response fields. Producers must not silently change documented semantics. Keep old major versions available until consumers migrate under an announced deprecation policy.
- Each new operation needs typed request/success schemas, explicit status codes, reusable Problem responses, security review, correlation header, pagination/filter policy where applicable, and idempotency for non-idempotent POSTs.
- Run `pnpm validate:openapi` locally. CI runs Redocly's OpenAPI 3.1 lint plus project-specific REST convention checks on every branch and PR.
