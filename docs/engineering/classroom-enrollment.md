# Classroom enrollment — TM-37

Canonical API: `/api/v1/classrooms`; `/api/v1/classes` in the SRS is conceptual naming. Join means entering a valid code, previewing the class and confirming it. There is no Diagnostic or guardian gate. The user instruction of 18/10/2026 removes consent from TM-37; parent modules TM-35/TM-102 only read child data under their own authorization.

## Student flow

Sign in as a student and open `/classrooms`. A teacher invitation links to `/classrooms?code=ABCD2345`. It pre-fills the code and still requires confirmation. A pending class code survives sign-in in per-tab storage and is cleared when the form opens. The authorization callback returns directly to the invitation form after sign-in. Callback destinations are constrained to the app origin.

- `POST /classrooms/join-preview` accepts `{code}` and returns class ID, name, subject and grade. It uses an unlocked read-only query.
- `POST /classrooms/join` accepts `{code, classroomId}`. The server resolves the target workspace from the code and the student from the authenticated context. A mismatch, invalid/expired code, archived/full class or inactive enrollment is rejected. Authentication, active membership, current `CLASSROOM_JOIN` permission and target-workspace suspension are checked on the server.
- The student's own workspace goes in `X-Tenant-Id`. No teacher-workspace membership is created. Neither POST requires `Idempotency-Key`: duplicate prevention is by unique student/class enrollment, with the original `joinedAt` returned for eligible retries; this is not header-keyed response replay.
- `GET /classrooms/my-enrollments?page=0&size=20` lists only the authenticated student's enrollments across teacher workspaces, including non-active history. Page size is 1–100. The response never includes class codes or teacher workspace membership.
- `POST /classrooms/my-enrollments/{enrollmentId}/withdraw` verifies ownership, records `WITHDRAWN` and retains the original join time. Other students' references return 404. Removal/withdrawal cannot be undone by entering the same class code.

## Teacher controls and roster

Active classes have **Cấu hình tham gia lớp**: set capacity (blank means unlimited), set/clear expiry (local device time, sent as UTC), rotate a code, or stop receiving students immediately. Settings and rotation require current teacher management authorization and tenant checks. Rotation invalidates the previous code. Capacity cannot be lower than the active enrollment count. Archived classes cannot change join settings or rotate codes.

- `GET /classrooms/{classroomId}/join-settings` returns the current code, capacity and expiry.
- `PUT /classrooms/{classroomId}/join-settings` accepts `{capacity, joinCodeExpiresAt}`; null clears a setting. There is no consent field.
- `POST /classrooms/{classroomId}/join-code/rotate` intentionally issues a new code on every call; no header-key replay is promised.
- `POST /classrooms/{classroomId}/enrollments/{enrollmentId}/remove` records `REMOVED`. Repeating removal is a no-op. It does not erase history or automatically allow rejoining. A management permission is required even if the caller can read the roster.

The roster loads only when **Danh sách học sinh** is opened. Closing unmounts its fetch; next/previous controls fetch one page. `GET /classrooms/{classroomId}/enrollments?page=0&size=20` returns `{items,page,size,totalItems,totalPages,hasNext}`, ordered by join time and enrollment ID, backed by a composite index. Identity lookup is batched per page through a public identity input port. Email is returned only with current `CLASSROOM_ROSTER_EMAIL_READ` permission and active workspace membership; a normal teacher's `CLASSROOM_READ` alone receives null email. The UI displays a neutral row label instead. Existing RBAC administration can explicitly grant or deny this permission.

## Persistence, events and bounds

JPA/MapStruct implement persistence. The database generates UTC `joinedAt`; `(workspace_id,classroom_id,student_id)` is unique. Confirmation, settings writes, rotation and lifecycle changes serialize on the class row. Preview never locks it. Lock/query timeout hints bound lock wait to three seconds; join/control transactions have a five-second deadline. Lock failures return 409 `CLASSROOM_JOIN_BUSY` with a Vietnamese message and correlation ID. Input/page errors return 422 with field details. Invalid codes return 404; archived/full/inactive enrollment conflicts return 409. Missing tenant, forged tenant and cross-tenant resource access retain 400/403/404.

`classroom.enrollment.created` v1 is written to the outbox in the enrollment transaction, once for a new enrollment; eligible retries do not publish again. Payload: enrollment ID, class ID, student UUID, status and original join time. `classroom.enrollment.status.changed` v1 records removal/withdrawal with previous/new status, actor and change time. Events contain no email or join code and are partitioned by the teacher workspace. Kafka delivery is asynchronous and at least once; consumers deduplicate event IDs. No event or enrollment grants historical assignment access or creates Diagnostics. Event-persistence failure rolls back enrollment creation.

Migration history remains immutable. `V202610180001` indexes the roster; `V202610180002` adds lifecycle audit and `CLASSROOM_JOIN` / `CLASSROOM_ROSTER_EMAIL_READ`; `V202610180003` drops the old consent table and column. Legacy consent rows are removed by that migration by explicit scope change, not migrated into a parent gate. The schema drop requires a coordinated rollout: old binaries still referencing the retired fields/table are not compatible with the new schema. Metadata edits preserve join settings and rotated codes using managed-entity mapping and dynamic updates.

Authenticated general API rate limits use the verified JWT subject, independent of client IP; a caller cannot obtain another bucket by changing tenant/IP headers. Authentication and unauthenticated calls retain IP buckets. Forwarded headers are not trusted by this filter. Deployments must configure trusted proxy handling/upstream protection and tune shared-IP login capacity separately.

## Review, architecture and privacy

See [ADR-007](../adr/0007-classroom-enrollment-access.md) for account-scoped enrollment access and [ADR-008](../adr/0008-account-anonymization-strategy.md) for the proposed erasure/retention strategy. Identity anonymization orchestration, retention periods and backup/export erasure remain product/privacy work; this branch does not claim an account-erasure workflow or legal sign-off.

Review #1/#3/#4/#5/#6/#7/#9 have implementations and regression coverage here. Review #2 is superseded by the explicit instruction to remove consent from classroom. The #8 strategy is documented but not an implemented identity-erasure endpoint. Teacher restoration/reactivation is not included; non-active enrollment cannot reactivate itself. Assignment consumers and parent reads must implement their own authorization and do not infer access from the presence of a historical enrollment.

API contract 0.10.0 and event catalog v4 include these endpoints/events. The original, unreleased TM-37 roster array changed to a page object in 0.9.0; teacher-web and executable examples change together. Compatibility is checked against task base `e7fb446`, not a stale `origin/main` reference.

## Verification

Tests cover preview while another connection holds a write lock, bounded confirmation wait and retry, pagination, batch identity lookup, current email grants/denials, closed roster cards, code rotation/expiry, capacity, removal/withdrawal ownership, blocked rejoin, event de-duplication and transactional rollback. PostgreSQL Testcontainers applies migration history from an empty database. Domain, rate-limit, API-client and contract tests supplement the integration scenarios. No assessment data or maturity state is required to join.

Latest verification: 70 backend tests passed with Maven `verify` from an isolated copy of the same source (separate build output), and 37 frontend tests passed. All portals built and linted; the affected portals were rebuilt and linted again after final hook extraction. API/event contract validation and compatibility against `e7fb446` passed. No tests were disabled to obtain these results.
