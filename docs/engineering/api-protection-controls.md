# API protection controls

Task: TM-115 — Implement API protection controls.

## Response contract

Successful JSON responses use one stable envelope:

```json
{
  "success": true,
  "code": "REQUEST_SUCCEEDED",
  "message": "Yêu cầu đã được xử lý thành công.",
  "data": {},
  "meta": {
    "timestamp": "2026-09-23T00:00:00Z",
    "correlationId": "c711cb08-3ef4-4d86-b1f0-c41cae0bd895"
  }
}
```

`data` is the endpoint payload. HTTP `204` has no body. Failures continue to use
`application/problem+json` with `code`, safe Vietnamese `detail`, `correlationId`, and optional
`errors[]` containing JSON Pointer fields. The frontend `@teachmate/api-client` unwraps success
responses and throws `ApiError` containing the backend message and field errors. Feature UIs must
display `error.message` and may map `fieldErrors` to individual inputs.

## Validation and safe errors

- Bean validation rejects malformed input with HTTP 422 and stable field codes.
- Invalid JSON, path/header types, oversized multipart requests and unsupported files have explicit
  4xx responses.
- The final exception boundary logs the full server exception with its correlation ID, but only
  returns a generic Vietnamese 500 response. Stack traces, SQL details, account existence and
  secrets are never returned.

## Browser and transport policy

- CORS accepts exact origins from `AUTH_ALLOWED_ORIGINS`; wildcards and non-local HTTP origins fail
  at startup. Credentials are enabled because refresh tokens use HttpOnly cookies.
- The server generates a correlation ID for each request. A valid client-supplied
  `X-Correlation-ID` contributes up to 91 characters as a reference prefix before the fresh UUID.
- Allowed methods and headers are explicit. `X-Correlation-ID`, rate-limit information and
  `Retry-After` are exposed to browser clients.
- API responses set a deny-by-default Content Security Policy, `frame-ancestors 'none'`,
  `Referrer-Policy: no-referrer`, restrictive `Permissions-Policy`, and Spring Security's default
  cache, MIME-sniffing and frame protections. HSTS is emitted for HTTPS requests.

## Rate limiting

Credential endpoints (login, registration, Google sign-in, email verification confirmation and resend) retain strict fixed-window IP limits. Session upkeep (authorization-code exchange, refresh and logout) uses a separate, larger IP bucket: those calls prove possession of a one-time code or refresh cookie, and a class sharing one school NAT must not exhaust the credential bucket simply by opening portals. Portals only attempt a startup refresh when that browser previously held a session for the portal (a non-secret `localStorage` hint), so anonymous portal visits normally make no refresh call. The central identity app explicitly restores without a hint to recognise existing refresh cookies; browsers that block local storage also fall back to cookie restoration. Other API requests use the verified JWT subject when authenticated and the remote address otherwise. The filter runs after bearer authentication; it never parses an unverified token or trusts a caller-supplied forwarding/tenant header as the account bucket key. Authenticated `/auth/me` requests use the general account bucket, so a class sharing one NAT does not share a single general quota.

| Variable | Default | Meaning |
| --- | ---: | --- |
| `API_RATE_LIMIT_PROVIDER` | `redis` | Shared `redis` or test-only `memory` adapter |
| `API_RATE_LIMIT_AUTH_CAPACITY` | 30 | Login/register/Google/verification confirm/resend requests per window |
| `API_RATE_LIMIT_SESSION_CAPACITY` | 300 | Token exchange/refresh/logout requests per window |
| `API_RATE_LIMIT_TELEMETRY_CAPACITY` | 60 | Telemetry POST requests per account/window using `telemetry:account:<sub>` |
| `API_RATE_LIMIT_GENERAL_CAPACITY` | 240 | Other API requests per window |
| `API_RATE_LIMIT_WINDOW` | `PT1M` | ISO-8601 window duration |

Rejected requests return HTTP 429, `Retry-After`, `RATE_LIMIT_EXCEEDED`, and a safe message. The
default adapter uses Redis and an atomic Lua script, so counters and TTLs are shared by every
`core-service` replica. Keys contain a SHA-256 digest instead of the caller address. Redis failure is
fail-closed with a short retry delay, preventing an outage from disabling abuse protection. Tests
can select the bounded in-memory adapter with `API_RATE_LIMIT_PROVIDER=memory`. Do not trust
`X-Forwarded-For` directly. Configure the platform's trusted-proxy support before deriving keys from
forwarded headers.

Telemetry uses a separate account bucket. The default body limit of 262144 bytes
(`TELEMETRY_MAX_BATCH_BYTES`) covers both Content-Length and chunked input. The batch allows
1–100 events. Clock skew defaults to `PT5M` (`TELEMETRY_CLOCK_SKEW`). Each string in
`value`, `from` or `to` allows up to 64 characters and each array up to 20 items.
These are **giá trị MVP, rà lại sau k6**. See [telemetry ingestion](telemetry-ingestion.md).

## File validation

Every future multipart upload endpoint must call `FileUploadValidator` before storing or parsing a
file. It currently permits PDF, PNG and JPEG and checks:

- non-empty content and a configurable 15 MiB limit;
- filename length, path traversal and required extension;
- exact allowlisted MIME type;
- file signature (magic bytes), not only client metadata.

Limits are configured with `API_UPLOAD_MAX_BYTES`, `API_UPLOAD_MAX_SIZE`, and
`API_UPLOAD_MAX_REQUEST_SIZE`. Store accepted files under generated object keys, never the supplied
filename. Document/import-specific scanners (PDF parser limits, malware scan and archive-bomb
protection) must run before an upload is promoted from quarantine.

## Verification

```bash
mvn -f apps/core-service/pom.xml spotless:check test
pnpm test:web
pnpm typecheck:web
pnpm validate:openapi
```

Email verification also silently limits each account to one mail per 60 seconds and five per 24 hours per mail kind. See [email verification](email-verification.md).
